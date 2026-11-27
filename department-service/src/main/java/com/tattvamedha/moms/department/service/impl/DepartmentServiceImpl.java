package com.tattvamedha.moms.department.service.impl;

import com.tattvamedha.moms.department.dto.request.*;
import com.tattvamedha.moms.department.dto.response.*;
import com.tattvamedha.moms.department.entity.*;
import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import com.tattvamedha.moms.department.exception.ConflictException;
import com.tattvamedha.moms.department.exception.ForbiddenOperationException;
import com.tattvamedha.moms.department.exception.InvalidRequestException;
import com.tattvamedha.moms.department.exception.ResourceNotFoundException;
import com.tattvamedha.moms.department.mapper.DepartmentMapper;
import com.tattvamedha.moms.department.repository.*;
import com.tattvamedha.moms.department.security.CurrentActor;
import com.tattvamedha.moms.department.security.DepartmentAccessGuard;
import com.tattvamedha.moms.department.service.DepartmentAuditService;
import com.tattvamedha.moms.department.service.DepartmentService;
import com.tattvamedha.moms.department.specification.DepartmentSpecifications;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentServiceImpl implements DepartmentService {
    private static final Logger log = LoggerFactory.getLogger(DepartmentServiceImpl.class);

    private final DepartmentRepository departments;
    private final DepartmentHeadAssignmentRepository heads;
    private final DepartmentSpecialtyRepository specialties;
    private final DepartmentServiceMappingRepository serviceMappings;
    private final DepartmentLocationMappingRepository locationMappings;
    private final DepartmentStatusHistoryRepository histories;
    private final DepartmentAuditLogRepository audits;
    private final DepartmentMapper mapper;
    private final DepartmentAccessGuard guard;
    private final DepartmentAuditService auditService;

    public DepartmentServiceImpl(
            DepartmentRepository departments,
            DepartmentHeadAssignmentRepository heads,
            DepartmentSpecialtyRepository specialties,
            DepartmentServiceMappingRepository serviceMappings,
            DepartmentLocationMappingRepository locationMappings,
            DepartmentStatusHistoryRepository histories,
            DepartmentAuditLogRepository audits,
            DepartmentMapper mapper,
            DepartmentAccessGuard guard,
            DepartmentAuditService auditService) {
        this.departments = departments;
        this.heads = heads;
        this.specialties = specialties;
        this.serviceMappings = serviceMappings;
        this.locationMappings = locationMappings;
        this.histories = histories;
        this.audits = audits;
        this.mapper = mapper;
        this.guard = guard;
        this.auditService = auditService;
    }

    @Override
    @Transactional
    public DepartmentResponse create(CreateDepartmentRequest request, CurrentActor actor) {
        guard.requireHospitalScope(actor, request.tenantId(), request.hospitalId());
        if (!actor.primeSuperAdmin()
                && !actor.has("department.create")) {
            throw new ForbiddenOperationException("Department creation authority is required");
        }

        String code = normalizeCode(request.departmentCode());
        if (departments.existsByHospitalIdAndDepartmentCodeIgnoreCaseAndDeletedFalse(request.hospitalId(), code)) {
            throw new ConflictException("Department code already exists in this hospital");
        }

        validateParent(request.parentDepartmentId(), request.tenantId(), request.hospitalId(), null);

        Department department = new Department();
        department.setTenantId(request.tenantId());
        department.setHospitalId(request.hospitalId());
        department.setParentDepartmentId(request.parentDepartmentId());
        department.setDepartmentCode(code);
        apply(department, request);
        department.setStatus(DepartmentStatus.DRAFT);
        department.setCreatedBy(actor.userId());
        department = departments.save(department);

        recordStatus(department, null, DepartmentStatus.DRAFT, "Department created", actor.userId());
        auditService.record(department, actor.userId(), "DEPARTMENT_CREATED", "Department", department.getId(), "Department " + code + " created");
        log.info("Department created departmentId={} tenantId={} hospitalId={} actorId={}", department.getId(), department.getTenantId(), department.getHospitalId(), actor.userId());
        return mapper.department(department);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DepartmentResponse> list(
            UUID tenantId,
            UUID hospitalId,
            UUID parentDepartmentId,
            DepartmentType type,
            DepartmentStatus status,
            String search,
            Pageable pageable,
            CurrentActor actor) {

        UUID tenantScope;
        UUID hospitalScope;
        if (actor.primeSuperAdmin()) {
            tenantScope = tenantId;
            hospitalScope = hospitalId;
        } else {
            if (actor.organizationId() == null) {
                throw new ForbiddenOperationException("Authenticated user has no tenant scope (organizationId is missing)");
            }
            if (tenantId != null) guard.requireTenantScope(actor, tenantId);
            tenantScope = actor.organizationId();

            if (actor.hospitalId() != null) {
                // Hospital staff see their own hospital; a multi-hospital staff member may also list a hospital
                // auth-service confirmed for this request. Anything else is refused, never widened.
                if (hospitalId != null && !Objects.equals(actor.hospitalId(), hospitalId)
                        && !com.tattvamedha.moms.common.authz.AuthzContext.hospitalAuthorized(actor.organizationId(), hospitalId)) {
                    throw new ForbiddenOperationException("You do not have access to this hospital.");
                }
                hospitalScope = hospitalId != null ? hospitalId : actor.hospitalId();
            } else {
                hospitalScope = hospitalId;
            }
        }

        Specification<Department> specification = Specification.<Department>unrestricted()
                .and(DepartmentSpecifications.notDeleted())
                .and(DepartmentSpecifications.tenant(tenantScope))
                .and(DepartmentSpecifications.hospital(hospitalScope))
                .and(DepartmentSpecifications.parent(parentDepartmentId))
                .and(DepartmentSpecifications.type(type))
                .and(DepartmentSpecifications.status(status))
                .and(DepartmentSpecifications.search(search));

        log.debug("Listing departments actorId={} tenantScope={} hospitalScope={} type={} status={} searchPresent={} page={} size={}",
                actor.userId(), tenantScope, hospitalScope, type, status, search != null && !search.isBlank(), pageable.getPageNumber(), pageable.getPageSize());
        return departments.findAll(specification, pageable).map(mapper::department);
    }

    @Override
    @Transactional(readOnly = true)
    public DepartmentResponse get(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return mapper.department(department);
    }

    @Override
    @Transactional
    public DepartmentResponse update(UUID id, UpdateDepartmentRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);

        String code = normalizeCode(request.departmentCode());
        if (departments.existsByHospitalIdAndDepartmentCodeIgnoreCaseAndIdNotAndDeletedFalse(department.getHospitalId(), code, id)) {
            throw new ConflictException("Department code already exists in this hospital");
        }
        validateParent(request.parentDepartmentId(), department.getTenantId(), department.getHospitalId(), id);

        department.setParentDepartmentId(request.parentDepartmentId());
        department.setDepartmentCode(code);
        apply(department, request);
        department.setUpdatedBy(actor.userId());
        department = departments.save(department);
        auditService.record(department, actor.userId(), "DEPARTMENT_UPDATED", "Department", id, "Department master updated");
        return mapper.department(department);
    }

    @Override
    @Transactional
    public DepartmentResponse changeStatus(UUID id, ChangeDepartmentStatusRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentStatus from = department.getStatus();
        if (from == request.status()) throw new InvalidRequestException("The department is already " + request.status().name().toLowerCase().replace('_', ' ') + ".");
        if (from == DepartmentStatus.ARCHIVED) throw new InvalidRequestException("Archived department cannot change status");
        if (request.status() == DepartmentStatus.ARCHIVED && !actor.primeSuperAdmin()) {
            throw new ForbiddenOperationException("Only Prime Super Admin can archive a department");
        }
        department.setStatus(request.status());
        if (request.status() == DepartmentStatus.ARCHIVED) department.setDeleted(true);
        department.setUpdatedBy(actor.userId());
        department = departments.save(department);
        recordStatus(department, from, request.status(), request.reason().trim(), actor.userId());
        auditService.record(department, actor.userId(), "DEPARTMENT_STATUS_CHANGED", "Department", id, from + " -> " + request.status());
        return mapper.department(department);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentHeadAssignmentResponse> headAssignments(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return heads.findAllByDepartmentIdOrderByStartedOnDescCreatedAtDesc(id).stream().map(this::headResponse).toList();
    }

    @Override
    @Transactional
    public DepartmentHeadAssignmentResponse assignHead(UUID id, AssignDepartmentHeadRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        LocalDate start = request.startedOn() == null ? LocalDate.now() : request.startedOn();
        heads.findFirstByDepartmentIdAndActiveTrueOrderByStartedOnDescCreatedAtDesc(id).ifPresent(existing -> {
            existing.setActive(false);
            existing.setEndedOn(start);
            existing.setUpdatedBy(actor.userId());
            heads.save(existing);
        });
        DepartmentHeadAssignment assignment = new DepartmentHeadAssignment();
        assignment.setDepartmentId(id);
        assignment.setStaffId(request.staffId());
        assignment.setStaffDisplayName(request.staffDisplayName().trim());
        assignment.setStartedOn(start);
        assignment.setNotes(trimToNull(request.notes()));
        assignment.setCreatedBy(actor.userId());
        assignment = heads.save(assignment);

        department.setHeadStaffId(request.staffId());
        department.setHeadStaffDisplayName(request.staffDisplayName().trim());
        department.setUpdatedBy(actor.userId());
        departments.save(department);
        auditService.record(department, actor.userId(), "DEPARTMENT_HEAD_ASSIGNED", "DepartmentHeadAssignment", assignment.getId(), request.staffDisplayName().trim());
        return headResponse(assignment);
    }

    @Override
    @Transactional
    public void clearHead(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        heads.findFirstByDepartmentIdAndActiveTrueOrderByStartedOnDescCreatedAtDesc(id).ifPresent(existing -> {
            existing.setActive(false);
            existing.setEndedOn(LocalDate.now());
            existing.setUpdatedBy(actor.userId());
            heads.save(existing);
        });
        department.setHeadStaffId(null);
        department.setHeadStaffDisplayName(null);
        department.setUpdatedBy(actor.userId());
        departments.save(department);
        auditService.record(department, actor.userId(), "DEPARTMENT_HEAD_CLEARED", "Department", id, "Department head assignment cleared");
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentSpecialtyResponse> specialties(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return specialties.findAllByDepartmentIdOrderBySpecialtyNameAsc(id).stream().map(this::specialtyResponse).toList();
    }

    @Override
    @Transactional
    public DepartmentSpecialtyResponse addSpecialty(UUID id, DepartmentSpecialtyRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        String code = normalizeCode(request.specialtyCode());
        DepartmentSpecialty specialty = specialties.findByDepartmentIdAndSpecialtyCodeIgnoreCase(id, code).orElseGet(DepartmentSpecialty::new);
        if (specialty.getId() != null && specialty.isActive()) throw new ConflictException("Specialty is already mapped to this department");
        specialty.setDepartmentId(id);
        specialty.setSpecialtyCode(code);
        specialty.setSpecialtyName(request.specialtyName().trim());
        specialty.setDescription(trimToNull(request.description()));
        specialty.setActive(true);
        if (specialty.getId() == null) specialty.setCreatedBy(actor.userId()); else specialty.setUpdatedBy(actor.userId());
        specialty = specialties.save(specialty);
        auditService.record(department, actor.userId(), "DEPARTMENT_SPECIALTY_ADDED", "DepartmentSpecialty", specialty.getId(), specialty.getSpecialtyName());
        return specialtyResponse(specialty);
    }

    @Override
    @Transactional
    public void removeSpecialty(UUID id, UUID specialtyId, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentSpecialty specialty = specialties.findByIdAndDepartmentId(specialtyId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Department specialty not found"));
        specialty.setActive(false);
        specialty.setUpdatedBy(actor.userId());
        specialties.save(specialty);
        auditService.record(department, actor.userId(), "DEPARTMENT_SPECIALTY_REMOVED", "DepartmentSpecialty", specialtyId, specialty.getSpecialtyName());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentServiceMappingResponse> serviceMappings(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return serviceMappings.findAllByDepartmentIdOrderByServiceNameAsc(id).stream().map(this::serviceResponse).toList();
    }

    @Override
    @Transactional
    public DepartmentServiceMappingResponse addServiceMapping(UUID id, DepartmentServiceMappingRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentServiceMapping mapping = serviceMappings.findByDepartmentIdAndHealthcareServiceId(id, request.healthcareServiceId()).orElseGet(DepartmentServiceMapping::new);
        if (mapping.getId() != null && mapping.isActive()) throw new ConflictException("Healthcare service is already mapped to this department");
        mapping.setDepartmentId(id);
        mapping.setHealthcareServiceId(request.healthcareServiceId());
        mapping.setServiceCode(trimToNull(request.serviceCode()));
        mapping.setServiceName(request.serviceName().trim());
        mapping.setActive(true);
        if (mapping.getId() == null) mapping.setCreatedBy(actor.userId()); else mapping.setUpdatedBy(actor.userId());
        mapping = serviceMappings.save(mapping);
        auditService.record(department, actor.userId(), "DEPARTMENT_SERVICE_MAPPED", "DepartmentServiceMapping", mapping.getId(), mapping.getServiceName());
        return serviceResponse(mapping);
    }

    @Override
    @Transactional
    public void removeServiceMapping(UUID id, UUID mappingId, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentServiceMapping mapping = serviceMappings.findByIdAndDepartmentId(mappingId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Department service mapping not found"));
        mapping.setActive(false);
        mapping.setUpdatedBy(actor.userId());
        serviceMappings.save(mapping);
        auditService.record(department, actor.userId(), "DEPARTMENT_SERVICE_UNMAPPED", "DepartmentServiceMapping", mappingId, mapping.getServiceName());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentLocationMappingResponse> locationMappings(UUID id, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return locationMappings.findAllByDepartmentIdOrderByLocationNameAsc(id).stream().map(this::locationResponse).toList();
    }

    @Override
    @Transactional
    public DepartmentLocationMappingResponse addLocationMapping(UUID id, DepartmentLocationMappingRequest request, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentLocationMapping mapping = locationMappings.findByDepartmentIdAndServiceLocationId(id, request.serviceLocationId()).orElseGet(DepartmentLocationMapping::new);
        if (mapping.getId() != null && mapping.isActive()) throw new ConflictException("Hospital service location is already mapped to this department");
        mapping.setDepartmentId(id);
        mapping.setServiceLocationId(request.serviceLocationId());
        mapping.setLocationCode(trimToNull(request.locationCode()));
        mapping.setLocationName(request.locationName().trim());
        mapping.setLocationType(trimToNull(request.locationType()));
        mapping.setActive(true);
        if (mapping.getId() == null) mapping.setCreatedBy(actor.userId()); else mapping.setUpdatedBy(actor.userId());
        mapping = locationMappings.save(mapping);
        auditService.record(department, actor.userId(), "DEPARTMENT_LOCATION_MAPPED", "DepartmentLocationMapping", mapping.getId(), mapping.getLocationName());
        return locationResponse(mapping);
    }

    @Override
    @Transactional
    public void removeLocationMapping(UUID id, UUID mappingId, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireManage(actor, department);
        DepartmentLocationMapping mapping = locationMappings.findByIdAndDepartmentId(mappingId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Department location mapping not found"));
        mapping.setActive(false);
        mapping.setUpdatedBy(actor.userId());
        locationMappings.save(mapping);
        auditService.record(department, actor.userId(), "DEPARTMENT_LOCATION_UNMAPPED", "DepartmentLocationMapping", mappingId, mapping.getLocationName());
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<DepartmentStatusHistoryResponse> history(UUID id, int page, int size, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return com.tattvamedha.moms.common.api.PageResponse.of(histories.findByDepartmentId(id, com.tattvamedha.moms.common.api.PageRequests.newestFirst(page, size)), h -> new DepartmentStatusHistoryResponse(h.getId(), h.getFromStatus(), h.getToStatus(), h.getReason(), h.getChangedBy(), h.getCreatedAt()));
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<DepartmentAuditResponse> audit(UUID id, int page, int size, CurrentActor actor) {
        Department department = requiredDepartment(id);
        guard.requireRead(actor, department);
        return com.tattvamedha.moms.common.api.PageResponse.of(audits.findByDepartmentId(id, com.tattvamedha.moms.common.api.PageRequests.newestFirst(page, size)), a -> new DepartmentAuditResponse(a.getId(), a.getActorId(), a.getAction(), a.getEntityType(), a.getEntityId(), a.getDescription(), a.getCorrelationId(), a.getCreatedAt()));
    }

    private Department requiredDepartment(UUID id) {
        return departments.findByIdAndDeletedFalse(id).orElseThrow(() -> new ResourceNotFoundException("Department not found"));
    }

    private void validateParent(UUID parentId, UUID tenantId, UUID hospitalId, UUID currentDepartmentId) {
        if (parentId == null) return;
        if (Objects.equals(parentId, currentDepartmentId)) throw new InvalidRequestException("A department cannot be its own parent");
        Department parent = requiredDepartment(parentId);
        if (!Objects.equals(parent.getTenantId(), tenantId) || !Objects.equals(parent.getHospitalId(), hospitalId)) {
            throw new InvalidRequestException("Parent department must belong to the same tenant and hospital");
        }
        UUID cursor = parent.getParentDepartmentId();
        int depth = 0;
        while (cursor != null && currentDepartmentId != null) {
            if (Objects.equals(cursor, currentDepartmentId)) throw new InvalidRequestException("Department hierarchy cannot contain a cycle");
            if (++depth > 100) throw new InvalidRequestException("Department hierarchy is too deep");
            Department next = requiredDepartment(cursor);
            cursor = next.getParentDepartmentId();
        }
    }

    private void apply(Department department, CreateDepartmentRequest request) {
        department.setDepartmentName(request.departmentName().trim());
        department.setShortName(trimToNull(request.shortName()));
        department.setDepartmentType(request.departmentType());
        department.setDescription(trimToNull(request.description()));
        department.setEmail(trimToNull(request.email()));
        department.setPhone(trimToNull(request.phone()));
        department.setCostCenterCode(trimToNull(request.costCenterCode()));
    }

    private void apply(Department department, UpdateDepartmentRequest request) {
        department.setDepartmentName(request.departmentName().trim());
        department.setShortName(trimToNull(request.shortName()));
        department.setDepartmentType(request.departmentType());
        department.setDescription(trimToNull(request.description()));
        department.setEmail(trimToNull(request.email()));
        department.setPhone(trimToNull(request.phone()));
        department.setCostCenterCode(trimToNull(request.costCenterCode()));
    }

    private void recordStatus(Department department, DepartmentStatus from, DepartmentStatus to, String reason, UUID actorId) {
        DepartmentStatusHistory history = new DepartmentStatusHistory();
        history.setDepartmentId(department.getId());
        history.setFromStatus(from);
        history.setToStatus(to);
        history.setReason(reason);
        history.setChangedBy(actorId);
        history.setCreatedBy(actorId);
        histories.save(history);
    }

    private DepartmentHeadAssignmentResponse headResponse(DepartmentHeadAssignment h) {
        return new DepartmentHeadAssignmentResponse(h.getId(), h.getStaffId(), h.getStaffDisplayName(), h.getStartedOn(), h.getEndedOn(), h.isActive(), h.getNotes(), h.getCreatedAt());
    }
    private DepartmentSpecialtyResponse specialtyResponse(DepartmentSpecialty s) {
        return new DepartmentSpecialtyResponse(s.getId(), s.getSpecialtyCode(), s.getSpecialtyName(), s.getDescription(), s.isActive());
    }
    private DepartmentServiceMappingResponse serviceResponse(DepartmentServiceMapping s) {
        return new DepartmentServiceMappingResponse(s.getId(), s.getHealthcareServiceId(), s.getServiceCode(), s.getServiceName(), s.isActive());
    }
    private DepartmentLocationMappingResponse locationResponse(DepartmentLocationMapping l) {
        return new DepartmentLocationMappingResponse(l.getId(), l.getServiceLocationId(), l.getLocationCode(), l.getLocationName(), l.getLocationType(), l.isActive());
    }
    private String normalizeCode(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    private String trimToNull(String value) { if (value == null) return null; String v = value.trim(); return v.isEmpty() ? null : v; }
}

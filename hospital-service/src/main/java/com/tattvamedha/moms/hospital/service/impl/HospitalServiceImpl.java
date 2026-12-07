package com.tattvamedha.moms.hospital.service.impl;

import com.tattvamedha.moms.hospital.dto.request.ChangeHospitalStatusRequest;
import com.tattvamedha.moms.hospital.dto.request.CreateHospitalRequest;
import com.tattvamedha.moms.hospital.dto.request.UpdateHospitalRequest;
import com.tattvamedha.moms.hospital.dto.response.HospitalAuditResponse;
import com.tattvamedha.moms.hospital.dto.response.HospitalResponse;
import com.tattvamedha.moms.hospital.dto.response.HospitalStatusHistoryResponse;
import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.entity.HospitalStatusHistory;
import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;
import com.tattvamedha.moms.hospital.exception.ConflictException;
import com.tattvamedha.moms.hospital.exception.ForbiddenOperationException;
import com.tattvamedha.moms.hospital.exception.InvalidRequestException;
import com.tattvamedha.moms.hospital.exception.ResourceNotFoundException;
import com.tattvamedha.moms.hospital.integration.tenant.TenantDirectoryClient;
import com.tattvamedha.moms.hospital.mapper.HospitalMapper;
import com.tattvamedha.moms.hospital.repository.HospitalAuditLogRepository;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.repository.HospitalStatusHistoryRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.service.HospitalAuditService;
import com.tattvamedha.moms.hospital.service.HospitalService;
import com.tattvamedha.moms.hospital.specification.HospitalSpecifications;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HospitalServiceImpl implements HospitalService {

    private static final Logger log = LoggerFactory.getLogger(HospitalServiceImpl.class);

    private final HospitalRepository hospitals;
    private final HospitalStatusHistoryRepository histories;
    private final HospitalAuditLogRepository audits;
    private final HospitalMapper mapper;
    private final HospitalAccessGuard guard;
    private final HospitalAuditService auditService;
    private final TenantDirectoryClient tenantDirectory;
    /** Hospital licences (tenant-service). Null in unit tests that do not need it: then licensing is not checked. */
    private com.tattvamedha.moms.hospital.integration.licensing.HospitalLicenseClient licenses;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLicenses(com.tattvamedha.moms.hospital.integration.licensing.HospitalLicenseClient licenses) {
        this.licenses = licenses;
    }

    private boolean licensing() {
        return licenses != null && licenses.enabled();
    }

    /** Takes a licence now; if this transaction then fails, the licence is given back (compensation). */
    private void takeLicense(Hospital hospital, String key, UUID actorId) {
        if (!licensing()) return;
        var allocation = licenses.allocate(hospital.getTenantId(), hospital.getId(), hospital.getHospitalName(), key, actorId);
        if (allocation != null && allocation.created()
                && org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            UUID tenantId = hospital.getTenantId();
            UUID hospitalId = hospital.getId();
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            if (status != STATUS_COMMITTED) {
                                try {
                                    licenses.release(tenantId, hospitalId, "COMPENSATED", "Hospital change was not saved", actorId);
                                } catch (RuntimeException e) {
                                    log.error("Licence not given back after a failed hospital change hospitalId={}: {}", hospitalId, e.getMessage());
                                }
                            }
                        }
                    });
        }
    }

    public HospitalServiceImpl(
            HospitalRepository hospitals,
            HospitalStatusHistoryRepository histories,
            HospitalAuditLogRepository audits,
            HospitalMapper mapper,
            HospitalAccessGuard guard,
            HospitalAuditService auditService,
            TenantDirectoryClient tenantDirectory) {
        this.hospitals = hospitals;
        this.histories = histories;
        this.audits = audits;
        this.mapper = mapper;
        this.guard = guard;
        this.auditService = auditService;
        this.tenantDirectory = tenantDirectory;
    }

    @Override
    @Transactional
    public HospitalResponse create(
            CreateHospitalRequest request,
            CurrentActor actor,
            String authorizationHeader) {

        guard.requireTenantScope(actor, request.tenantId());
        tenantDirectory.assertTenantAccessible(request.tenantId(), authorizationHeader);

        String code = request.hospitalCode().trim().toUpperCase(Locale.ROOT);
        if (hospitals.existsByTenantIdAndHospitalCodeIgnoreCase(request.tenantId(), code)) {
            throw new ConflictException("Hospital code already exists in this tenant");
        }

        Hospital hospital = new Hospital();
        hospital.setId(UUID.randomUUID());
        hospital.setTenantId(request.tenantId());
        hospital.setHospitalCode(code);
        apply(hospital, request);
        hospital.setCreatedBy(actor.userId());
        // One licence per hospital, checked by tenant-service before the hospital exists (4 Dec 2026).
        takeLicense(hospital, "create-" + hospital.getId(), actor.userId());
        hospital = hospitals.saveAndFlush(hospital);

        recordStatus(
                hospital,
                null,
                HospitalStatus.DRAFT,
                "Hospital branch created",
                actor.userId()
        );
        auditService.record(
                hospital,
                actor.userId(),
                "HOSPITAL_CREATED",
                "Hospital",
                hospital.getId(),
                "Hospital " + code + " created"
        );

        log.info(
                "Hospital created hospitalId={} tenantId={} actorId={}",
                hospital.getId(),
                hospital.getTenantId(),
                actor.userId()
        );
        return mapper.hospital(hospital);
    }

    /**
     * Lists hospitals inside the actor's effective scope.
     *
     * <ul>
     *   <li>Prime Super Admin: all hospitals when tenantId is omitted, or one tenant when supplied.</li>
     *   <li>Tenant admin: hospitals only in JWT organizationId.</li>
     *   <li>Hospital admin: only JWT hospitalId inside JWT organizationId.</li>
     * </ul>
     */
    @Override
    @Transactional(readOnly = true)
    public Page<HospitalResponse> list(
            UUID tenantId,
            String search,
            HospitalStatus status,
            Pageable pageable,
            CurrentActor actor) {

        UUID tenantScope;
        UUID hospitalScope = null;

        if (actor.primeSuperAdmin()) {
            // For platform scope, tenantId is an optional filter rather than a requirement.
            tenantScope = tenantId;
        } else {
            if (actor.organizationId() == null) {
                throw new ForbiddenOperationException(
                        "Authenticated user has no tenant scope (organizationId is missing)"
                );
            }

            if (tenantId != null) {
                guard.requireTenantScope(actor, tenantId);
            }

            tenantScope = actor.organizationId();
            hospitalScope = actor.hospitalId();
        }

        Specification<Hospital> specification = Specification.<Hospital>unrestricted()
                .and(HospitalSpecifications.notDeleted())
                .and(HospitalSpecifications.tenant(tenantScope))
                .and(HospitalSpecifications.hospital(hospitalScope))
                .and(HospitalSpecifications.status(status))
                .and(HospitalSpecifications.search(search));

        log.debug(
                "Listing hospitals actorId={} prime={} tenantScope={} hospitalScope={} searchPresent={} status={} page={} size={}",
                actor.userId(),
                actor.primeSuperAdmin(),
                tenantScope,
                hospitalScope,
                search != null && !search.isBlank(),
                status,
                pageable.getPageNumber(),
                pageable.getPageSize()
        );

        return hospitals.findAll(specification, pageable).map(mapper::hospital);
    }

    @Override
    @Transactional(readOnly = true)
    public HospitalResponse get(UUID id, CurrentActor actor) {
        Hospital hospital = requiredHospital(id);
        guard.requireHospitalRead(actor, hospital);
        return mapper.hospital(hospital);
    }

    @Override
    @Transactional
    public HospitalResponse update(UUID id, UpdateHospitalRequest request, CurrentActor actor) {
        Hospital hospital = requiredHospital(id);
        guard.requireBranchAdministration(actor, hospital);
        apply(hospital, request);
        hospital.setUpdatedBy(actor.userId());
        hospital = hospitals.save(hospital);
        auditService.record(
                hospital,
                actor.userId(),
                "HOSPITAL_UPDATED",
                "Hospital",
                id,
                "Hospital master updated"
        );
        return mapper.hospital(hospital);
    }

    @Override
    @Transactional
    public HospitalResponse changeStatus(
            UUID id,
            ChangeHospitalStatusRequest request,
            CurrentActor actor) {

        Hospital hospital = requiredHospital(id);
        guard.requireBranchAdministration(actor, hospital);

        if (request.status() == HospitalStatus.ARCHIVED && !actor.primeSuperAdmin()) {
            throw new ForbiddenOperationException("Only Prime Super Admin can archive a hospital");
        }

        HospitalStatus from = hospital.getStatus();
        if (from == request.status()) {
            throw new InvalidRequestException("The hospital is already " + request.status().name().toLowerCase().replace('_', ' ') + ".");
        }
        if (from == HospitalStatus.ARCHIVED) {
            throw new InvalidRequestException("Archived hospital cannot change status");
        }

        // A hospital that is (re)activated, or brought back from closure, needs a licence and a subscription in force.
        if (licensing() && request.status() != HospitalStatus.CLOSED && request.status() != HospitalStatus.ARCHIVED) {
            boolean activating = request.status() == HospitalStatus.ACTIVE;
            if (activating || !licenses.holding(hospital.getTenantId(), hospital.getId()).licensed()) {
                takeLicense(hospital, "status-" + hospital.getId() + "-" + UUID.randomUUID(), actor.userId());
            }
        }

        hospital.setStatus(request.status());
        Instant now = Instant.now();
        if (request.status() == HospitalStatus.ACTIVE) {
            hospital.setActivatedAt(now);
        }
        if (request.status() == HospitalStatus.SUSPENDED) {
            hospital.setSuspendedAt(now);
        }
        if (request.status() == HospitalStatus.CLOSED) {
            hospital.setClosedAt(now);
        }
        if (request.status() == HospitalStatus.ARCHIVED) {
            hospital.setArchivedAt(now);
            hospital.setDeleted(true);
        }

        hospital.setUpdatedBy(actor.userId());
        hospital = hospitals.save(hospital);

        recordStatus(hospital, from, request.status(), request.reason(), actor.userId());
        auditService.record(
                hospital,
                actor.userId(),
                "HOSPITAL_STATUS_CHANGED",
                "Hospital",
                id,
                from + " -> " + request.status()
        );
        return mapper.hospital(hospital);
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<HospitalStatusHistoryResponse> history(UUID id, int page, int size, CurrentActor actor) {
        Hospital hospital = requiredHospital(id);
        guard.requireHospitalRead(actor, hospital);
        return com.tattvamedha.moms.common.api.PageResponse.of(histories.findByHospitalId(id, com.tattvamedha.moms.common.api.PageRequests.newestFirst(page, size)), history -> new HospitalStatusHistoryResponse(
                        history.getId(),
                        history.getFromStatus(),
                        history.getToStatus(),
                        history.getReason(),
                        history.getChangedBy(),
                        history.getCreatedAt()
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<HospitalAuditResponse> audit(UUID id, int page, int size, CurrentActor actor) {
        Hospital hospital = requiredHospital(id);
        guard.requireHospitalRead(actor, hospital);
        return com.tattvamedha.moms.common.api.PageResponse.of(audits.findByHospitalId(id, com.tattvamedha.moms.common.api.PageRequests.newestFirst(page, size)), audit -> new HospitalAuditResponse(
                        audit.getId(),
                        audit.getActorId(),
                        audit.getAction(),
                        audit.getEntityType(),
                        audit.getEntityId(),
                        audit.getDescription(),
                        audit.getCorrelationId(),
                        audit.getCreatedAt()
                ));
    }

    private Hospital requiredHospital(UUID id) {
        return hospitals.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
    }

    private void apply(Hospital hospital, CreateHospitalRequest request) {
        hospital.setHospitalName(request.hospitalName().trim());
        hospital.setLegalName(request.legalName());
        hospital.setHospitalType(request.hospitalType());
        hospital.setRegistrationNumber(request.registrationNumber());
        hospital.setTaxNumber(request.taxNumber());
        hospital.setEmail(request.email());
        hospital.setMobile(request.mobile());
        hospital.setWebsite(request.website());
        hospital.setTimezone(request.timezone());
        hospital.setOpenedOn(request.openedOn());
    }

    private void apply(Hospital hospital, UpdateHospitalRequest request) {
        hospital.setHospitalName(request.hospitalName().trim());
        hospital.setLegalName(request.legalName());
        hospital.setHospitalType(request.hospitalType());
        hospital.setRegistrationNumber(request.registrationNumber());
        hospital.setTaxNumber(request.taxNumber());
        hospital.setEmail(request.email());
        hospital.setMobile(request.mobile());
        hospital.setWebsite(request.website());
        hospital.setTimezone(request.timezone());
        hospital.setOpenedOn(request.openedOn());
    }

    private void recordStatus(
            Hospital hospital,
            HospitalStatus from,
            HospitalStatus to,
            String reason,
            UUID actorId) {

        HospitalStatusHistory history = new HospitalStatusHistory();
        history.setHospital(hospital);
        history.setFromStatus(from);
        history.setToStatus(to);
        history.setReason(reason);
        history.setChangedBy(actorId);
        history.setCreatedBy(actorId);
        histories.save(history);
    }
}

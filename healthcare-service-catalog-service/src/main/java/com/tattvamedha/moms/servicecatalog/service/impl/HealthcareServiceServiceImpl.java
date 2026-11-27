package com.tattvamedha.moms.servicecatalog.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.HealthcareServiceResponse;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
import com.tattvamedha.moms.servicecatalog.mapper.HealthcareServiceMapper;
import com.tattvamedha.moms.servicecatalog.repository.HealthcareServiceRepository;
import com.tattvamedha.moms.servicecatalog.repository.ServiceCategoryRepository;
import com.tattvamedha.moms.servicecatalog.service.HealthcareServiceService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class HealthcareServiceServiceImpl implements HealthcareServiceService {

    private static final Set<String> SORTABLE = Set.of("name", "code", "basePrice", "createdAt");

    private final HealthcareServiceRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final ServiceCategoryRepository serviceCategoryRepository;
    private final HealthcareServiceMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient departmentRefs;

    @Override
    @Transactional
    public HealthcareServiceResponse create(HealthcareServiceRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating healthcare service");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A healthcare service with this code already exists.");
        }
        departmentRefs.activeDepartment(scope, request.departmentId());
        HealthcareService entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setCategory(serviceCategoryRepository.findByIdAndTenantIdAndHospitalId(request.categoryId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service Category")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "HEALTHCARE_SERVICE_CREATED", "HealthcareService", entity.getId(), null, "Created");
        log.info("Healthcare service created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public HealthcareServiceResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare service"));
    }

    @Override
    @Transactional
    public HealthcareServiceResponse update(UUID id, HealthcareServiceRequest request) {
        Scope scope = scopes.hospitalScope();
        HealthcareService entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare service"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A healthcare service with this code already exists.");
        }
        if (request.departmentId() != null && !request.departmentId().equals(entity.getDepartmentId())) {
            departmentRefs.activeDepartment(scope, request.departmentId());
        }
        mapper.update(request, entity);
        entity.setCategory(serviceCategoryRepository.findByIdAndTenantIdAndHospitalId(request.categoryId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service Category")));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "HEALTHCARE_SERVICE_UPDATED", "HealthcareService", id, null, "Updated");
        log.info("Healthcare service updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<HealthcareServiceResponse> list(ServiceType serviceType, UUID categoryId, UUID departmentId, CatalogStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<HealthcareService>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("serviceType", serviceType), Specs.eq("category.id", categoryId), Specs.eq("departmentId", departmentId), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public HealthcareServiceResponse changeStatus(UUID id, HealthcareServiceStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        HealthcareService entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare service"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "HEALTHCARE_SERVICE_STATUS_CHANGED", "HealthcareService", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Healthcare service status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        com.tattvamedha.moms.common.security.Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        UUID hospitalId = scope.hospitalId();
        log.info("Permanent deletion requested type=healthcare service id={}", id);
        HealthcareService entity = repository.lockForDelete(id, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare service"));
        deletionGuard.requireInactive("healthcare service", entity.getStatus() == com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from price_list_entries where service_id = ?)", Boolean.class, id)),
                "HEALTHCARE_SERVICE_HAS_PRICES", id, "This service cannot be deleted because it has price list entries. Remove its prices first.");
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from service_package_items where service_id = ?)", Boolean.class, id)),
                "HEALTHCARE_SERVICE_IN_PACKAGE", id, "This service cannot be deleted because it is part of a service package. Remove it from the package first.");
        deletionGuard.requireUnusedElsewhere("healthcare service", id, tenantId, hospitalId, java.util.List.of(
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("billing-service", "healthcare-service", "patient charges"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("laboratory-service", "healthcare-service", "laboratory tests or orders"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("radiology-service", "healthcare-service", "imaging examinations or orders"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("treatment-service", "healthcare-service", "clinical orders"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("admission-service", "healthcare-service", "ward bed tariffs"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("appointment-service", "healthcare-service", "doctor schedules or appointments"),
                new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote("department-service", "healthcare-service", "department service mappings")));
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "HEALTHCARE_SERVICE_DELETED", "HealthcareService", id, null, "Permanently deleted");
        deletionGuard.afterCommit("healthcare service", id, () -> "tenantId=" + tenantId);
    }
}

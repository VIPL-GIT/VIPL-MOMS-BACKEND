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
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServiceCategoryResponse;
import com.tattvamedha.moms.servicecatalog.entity.ServiceCategory;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.mapper.ServiceCategoryMapper;
import com.tattvamedha.moms.servicecatalog.repository.ServiceCategoryRepository;
import com.tattvamedha.moms.servicecatalog.service.ServiceCategoryService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceCategoryServiceImpl implements ServiceCategoryService {

    private static final Set<String> SORTABLE = Set.of("name", "code", "createdAt");

    private final ServiceCategoryRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final ServiceCategoryMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ServiceCategoryResponse create(ServiceCategoryRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating service category");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A service category with this code already exists.");
        }
        ServiceCategory entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_CATEGORY_CREATED", "ServiceCategory", entity.getId(), null, "Created");
        log.info("Service category created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ServiceCategoryResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Service category"));
    }

    @Override
    @Transactional
    public ServiceCategoryResponse update(UUID id, ServiceCategoryRequest request) {
        Scope scope = scopes.hospitalScope();
        ServiceCategory entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service category"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A service category with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_CATEGORY_UPDATED", "ServiceCategory", id, null, "Updated");
        log.info("Service category updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ServiceCategoryResponse> list(CatalogStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<ServiceCategory>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ServiceCategoryResponse changeStatus(UUID id, ServiceCategoryStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        ServiceCategory entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service category"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_CATEGORY_STATUS_CHANGED", "ServiceCategory", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Service category status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        com.tattvamedha.moms.common.security.Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        UUID hospitalId = scope.hospitalId();
        log.info("Permanent deletion requested type=service category id={}", id);
        ServiceCategory entity = repository.lockForDelete(id, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Service category"));
        deletionGuard.requireInactive("service category", entity.getStatus() == com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from healthcare_services where category_id = ?)", Boolean.class, id)),
                "SERVICE_CATEGORY_HAS_SERVICES", id, "This category cannot be deleted because it contains services. Move or delete those services first.");
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "SERVICE_CATEGORY_DELETED", "ServiceCategory", id, null, "Permanently deleted");
        deletionGuard.afterCommit("service category", id, () -> "tenantId=" + tenantId);
    }
}

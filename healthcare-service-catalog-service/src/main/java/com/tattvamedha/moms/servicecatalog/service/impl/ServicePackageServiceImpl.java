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
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageResponse;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackage;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.mapper.ServicePackageMapper;
import com.tattvamedha.moms.servicecatalog.repository.ServicePackageRepository;
import com.tattvamedha.moms.servicecatalog.service.ServicePackageService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ServicePackageServiceImpl implements ServicePackageService {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final ServicePackageRepository repository;
    private final ServicePackageMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ServicePackageResponse create(ServicePackageRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating service package");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A service package with this code already exists.");
        }
        ServicePackage entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_CREATED", "ServicePackage", entity.getId(), null, "Created");
        log.info("Service package created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ServicePackageResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Service package"));
    }

    @Override
    @Transactional
    public ServicePackageResponse update(UUID id, ServicePackageRequest request) {
        Scope scope = scopes.hospitalScope();
        ServicePackage entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service package"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A service package with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_UPDATED", "ServicePackage", id, null, "Updated");
        log.info("Service package updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ServicePackageResponse> list(CatalogStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<ServicePackage>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public ServicePackageResponse changeStatus(UUID id, ServicePackageStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        ServicePackage entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service package"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_STATUS_CHANGED", "ServicePackage", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Service package status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}

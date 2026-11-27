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
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageItemRequest;

import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageItemResponse;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackageItem;

import com.tattvamedha.moms.servicecatalog.mapper.ServicePackageItemMapper;
import com.tattvamedha.moms.servicecatalog.repository.ServicePackageItemRepository;
import com.tattvamedha.moms.servicecatalog.repository.HealthcareServiceRepository;
import com.tattvamedha.moms.servicecatalog.repository.ServicePackageRepository;
import com.tattvamedha.moms.servicecatalog.service.ServicePackageItemService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ServicePackageItemServiceImpl implements ServicePackageItemService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final ServicePackageItemRepository repository;
    private final HealthcareServiceRepository healthcareServiceRepository;
    private final ServicePackageRepository servicePackageRepository;
    private final ServicePackageItemMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public ServicePackageItemResponse create(ServicePackageItemRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating package item");

        ServicePackageItem entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setServicePackage(servicePackageRepository.findByIdAndTenantIdAndHospitalId(request.servicePackageId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Service Package")));
        entity.setService(healthcareServiceRepository.findByIdAndTenantIdAndHospitalId(request.serviceId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare Service")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_ITEM_CREATED", "ServicePackageItem", entity.getId(), null, "Created");
        log.info("Package item created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ServicePackageItemResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Package item"));
    }

    @Override
    @Transactional
    public ServicePackageItemResponse update(UUID id, ServicePackageItemRequest request) {
        Scope scope = scopes.hospitalScope();
        ServicePackageItem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Package item"));

        mapper.update(request, entity);
        entity.setService(healthcareServiceRepository.findByIdAndTenantIdAndHospitalId(request.serviceId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Healthcare Service")));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_ITEM_UPDATED", "ServicePackageItem", id, null, "Updated");
        log.info("Package item updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        Scope scope = scopes.hospitalScope();
        ServicePackageItem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Package item"));
        repository.delete(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SERVICE_PACKAGE_ITEM_DELETED",
                "ServicePackageItem", id, null, "Removed from package");
        log.info("Package item deleted id={}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ServicePackageItemResponse> list(UUID servicePackageId, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<ServicePackageItem>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("servicePackage.id", servicePackageId), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }
}

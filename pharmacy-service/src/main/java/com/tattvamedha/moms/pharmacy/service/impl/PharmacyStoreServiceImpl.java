package com.tattvamedha.moms.pharmacy.service.impl;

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
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreRequest;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreStatusRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyStoreResponse;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;
import com.tattvamedha.moms.pharmacy.mapper.PharmacyStoreMapper;
import com.tattvamedha.moms.pharmacy.repository.PharmacyStoreRepository;
import com.tattvamedha.moms.pharmacy.service.PharmacyStoreService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PharmacyStoreServiceImpl implements PharmacyStoreService {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final PharmacyStoreRepository repository;
    private final PharmacyStoreMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public PharmacyStoreResponse create(PharmacyStoreRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating pharmacy store");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A pharmacy store with this code already exists.");
        }
        PharmacyStore entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STORE_CREATED", "PharmacyStore", entity.getId(), null, "Created");
        log.info("Pharmacy store created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PharmacyStoreResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy store"));
    }

    @Override
    @Transactional
    public PharmacyStoreResponse update(UUID id, PharmacyStoreRequest request) {
        Scope scope = scopes.hospitalScope();
        PharmacyStore entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy store"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A pharmacy store with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STORE_UPDATED", "PharmacyStore", id, null, "Updated");
        log.info("Pharmacy store updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PharmacyStoreResponse> list(StoreType storeType, StoreStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<PharmacyStore>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("storeType", storeType), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public PharmacyStoreResponse changeStatus(UUID id, PharmacyStoreStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        PharmacyStore entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy store"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STORE_STATUS_CHANGED", "PharmacyStore", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Pharmacy store status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }
}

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
import com.tattvamedha.moms.pharmacy.dto.request.StockPolicyRequest;

import com.tattvamedha.moms.pharmacy.dto.response.StockPolicyResponse;
import com.tattvamedha.moms.pharmacy.entity.StockPolicy;

import com.tattvamedha.moms.pharmacy.mapper.StockPolicyMapper;
import com.tattvamedha.moms.pharmacy.repository.StockPolicyRepository;
import com.tattvamedha.moms.pharmacy.repository.PharmacyStoreRepository;
import com.tattvamedha.moms.pharmacy.service.StockPolicyService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockPolicyServiceImpl implements StockPolicyService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final StockPolicyRepository repository;
    private final PharmacyStoreRepository pharmacyStoreRepository;
    private final StockPolicyMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public StockPolicyResponse create(StockPolicyRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating reorder policy");

        StockPolicy entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        entity.setStore(pharmacyStoreRepository.findByIdAndTenantIdAndHospitalId(request.storeId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy Store")));
        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "STOCK_POLICY_CREATED", "StockPolicy", entity.getId(), null, "Created");
        log.info("Reorder policy created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public StockPolicyResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Reorder policy"));
    }

    @Override
    @Transactional
    public StockPolicyResponse update(UUID id, StockPolicyRequest request) {
        Scope scope = scopes.hospitalScope();
        StockPolicy entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Reorder policy"));

        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "STOCK_POLICY_UPDATED", "StockPolicy", id, null, "Updated");
        log.info("Reorder policy updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<StockPolicyResponse> list(UUID storeId, UUID medicineId, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<StockPolicy>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("store.id", storeId), Specs.eq("medicineId", medicineId), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }
}

package com.tattvamedha.moms.inventory.service.impl;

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
import com.tattvamedha.moms.inventory.dto.request.SupplierRequest;
import com.tattvamedha.moms.inventory.dto.request.SupplierStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.SupplierResponse;
import com.tattvamedha.moms.inventory.entity.Supplier;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.mapper.SupplierMapper;
import com.tattvamedha.moms.inventory.repository.SupplierRepository;
import com.tattvamedha.moms.inventory.service.SupplierService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierServiceImpl implements SupplierService {

    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final SupplierRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final SupplierMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public SupplierResponse create(SupplierRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating supplier");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A supplier with this code already exists.");
        }
        Supplier entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SUPPLIER_CREATED", "Supplier", entity.getId(), null, "Created");
        log.info("Supplier created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public SupplierResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier"));
    }

    @Override
    @Transactional
    public SupplierResponse update(UUID id, SupplierRequest request) {
        Scope scope = scopes.hospitalScope();
        Supplier entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A supplier with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SUPPLIER_UPDATED", "Supplier", id, null, "Updated");
        log.info("Supplier updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> list(MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<Supplier>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status), Specs.search(q, "code", "name", "gstin"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public SupplierResponse changeStatus(UUID id, SupplierStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        Supplier entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SUPPLIER_STATUS_CHANGED", "Supplier", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Supplier status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        com.tattvamedha.moms.common.security.Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        UUID hospitalId = scope.hospitalId();
        log.info("Permanent deletion requested type=supplier id={}", id);
        Supplier entity = repository.lockForDelete(id, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier"));
        deletionGuard.requireInactive("supplier", entity.getStatus() == com.tattvamedha.moms.inventory.entity.enums.MasterStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from purchase_orders where supplier_id = ?)", Boolean.class, id)),
                "SUPPLIER_HAS_PURCHASE_HISTORY", id, "This supplier cannot be deleted because it has purchase history.");
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "SUPPLIER_DELETED", "Supplier", id, null, "Permanently deleted");
        deletionGuard.afterCommit("supplier", id, () -> "tenantId=" + tenantId);
    }
}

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
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryStoreResponse;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.mapper.InventoryStoreMapper;
import com.tattvamedha.moms.inventory.repository.InventoryStoreRepository;
import com.tattvamedha.moms.inventory.service.InventoryStoreService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryStoreServiceImpl implements InventoryStoreService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt");

    private final InventoryStoreRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final InventoryStoreMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient departmentRefs;

    @Override
    @Transactional
    public InventoryStoreResponse create(InventoryStoreRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating store");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A store with this code already exists.");
        }
        departmentRefs.activeDepartment(scope, request.departmentId());
        InventoryStore entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_STORE_CREATED", "InventoryStore", entity.getId(), null, "Created");
        log.info("Store created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryStoreResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Store"));
    }

    @Override
    @Transactional
    public InventoryStoreResponse update(UUID id, InventoryStoreRequest request) {
        Scope scope = scopes.hospitalScope();
        InventoryStore entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Store"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A store with this code already exists.");
        }
        if (request.departmentId() != null && !request.departmentId().equals(entity.getDepartmentId())) {
            departmentRefs.activeDepartment(scope, request.departmentId());
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_STORE_UPDATED", "InventoryStore", id, null, "Updated");
        log.info("Store updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryStoreResponse> list(MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc");
        var spec = Specs.<InventoryStore>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public InventoryStoreResponse changeStatus(UUID id, InventoryStoreStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        InventoryStore entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Store"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_STORE_STATUS_CHANGED", "InventoryStore", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Store status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        com.tattvamedha.moms.common.security.Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        UUID hospitalId = scope.hospitalId();
        log.info("Permanent deletion requested type=store id={}", id);
        InventoryStore entity = repository.lockForDelete(id, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Store"));
        deletionGuard.requireInactive("store", entity.getStatus() == com.tattvamedha.moms.inventory.entity.enums.MasterStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from stock_balances where store_id = ?)", Boolean.class, id)),
                "STORE_HAS_STOCK", id, "This store cannot be deleted because it holds stock records.");
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from purchase_orders where store_id = ?)", Boolean.class, id)),
                "STORE_HAS_PURCHASE_HISTORY", id, "This store cannot be deleted because it has purchase orders.");
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from purchase_requisitions where store_id = ?)", Boolean.class, id)),
                "STORE_HAS_REQUISITIONS", id, "This store cannot be deleted because it has purchase requisitions.");
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "INVENTORY_STORE_DELETED", "InventoryStore", id, null, "Permanently deleted");
        deletionGuard.afterCommit("store", id, () -> "tenantId=" + tenantId);
    }
}

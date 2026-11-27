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
import com.tattvamedha.moms.inventory.dto.request.InventoryItemRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.mapper.InventoryItemMapper;
import com.tattvamedha.moms.inventory.repository.InventoryItemRepository;
import com.tattvamedha.moms.inventory.service.InventoryItemService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryItemServiceImpl implements InventoryItemService {

    private static final Set<String> SORTABLE = Set.of("name", "code", "createdAt");

    private final InventoryItemRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final InventoryItemMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public InventoryItemResponse create(InventoryItemRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating item");
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCase(scope.tenantId(), scope.hospitalId(), request.code())) {
            throw new DuplicateResourceException("A item with this code already exists.");
        }
        InventoryItem entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_ITEM_CREATED", "InventoryItem", entity.getId(), null, "Created");
        log.info("Item created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryItemResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Item"));
    }

    @Override
    @Transactional
    public InventoryItemResponse update(UUID id, InventoryItemRequest request) {
        Scope scope = scopes.hospitalScope();
        InventoryItem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Item"));
        if (request.code() != null && repository.existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(scope.tenantId(), scope.hospitalId(), request.code(), id)) {
            throw new DuplicateResourceException("A item with this code already exists.");
        }
        mapper.update(request, entity);

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_ITEM_UPDATED", "InventoryItem", id, null, "Updated");
        log.info("Item updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryItemResponse> list(ItemCategory category, MasterStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "name,asc");
        var spec = Specs.<InventoryItem>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("category", category), Specs.eq("status", status), Specs.search(q, "code", "name"));
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @Transactional
    public InventoryItemResponse changeStatus(UUID id, InventoryItemStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        InventoryItem entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Item"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "INVENTORY_ITEM_STATUS_CHANGED", "InventoryItem", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Item status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        com.tattvamedha.moms.common.security.Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        UUID hospitalId = scope.hospitalId();
        log.info("Permanent deletion requested type=inventory item id={}", id);
        InventoryItem entity = repository.lockForDelete(id, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item"));
        deletionGuard.requireInactive("inventory item", entity.getStatus() == com.tattvamedha.moms.inventory.entity.enums.MasterStatus.ACTIVE, entity.getUpdatedAt(), id);
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from stock_balances where item_id = ?)", Boolean.class, id)),
                "INVENTORY_ITEM_HAS_STOCK", id, "This item cannot be deleted because it has stock records.");
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from purchase_order_lines where item_id = ?)", Boolean.class, id)),
                "INVENTORY_ITEM_HAS_PURCHASE_HISTORY", id, "This item cannot be deleted because it appears on purchase orders.");
        deletionGuard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from purchase_requisition_lines where item_id = ?)", Boolean.class, id)),
                "INVENTORY_ITEM_HAS_REQUISITIONS", id, "This item cannot be deleted because it appears on purchase requisitions.");
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "INVENTORY_ITEM_DELETED", "InventoryItem", id, null, "Permanently deleted");
        deletionGuard.afterCommit("inventory item", id, () -> "tenantId=" + tenantId);
    }
}

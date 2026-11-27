package com.tattvamedha.moms.inventory.service.impl;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.mapper.InventoryItemMapper;
import com.tattvamedha.moms.inventory.repository.InventoryItemRepository;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A picture of an inventory item or equipment, stored in the central file store and linked here by id. */
@Service
@RequiredArgsConstructor
public class InventoryItemImageService {

    private final InventoryItemRepository repository;
    private final InventoryItemMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final FileReferenceClient files;

    @Transactional
    public InventoryItemResponse setImage(UUID id, UUID fileId) {
        Scope scope = scopes.hospitalScope();
        InventoryItem item = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Inventory item"));
        UUID previous = item.getImageFileId();
        if (Objects.equals(previous, fileId)) {
            return mapper.toResponse(item);
        }
        if (fileId != null) {
            files.attach(scope, fileId, "INVENTORY_IMAGE", id);
        }
        item.setImageFileId(fileId);
        repository.saveAndFlush(item);
        if (previous != null) {
            files.retire(scope, previous, id);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, fileId == null ? "INVENTORY_IMAGE_REMOVED" : "INVENTORY_IMAGE_UPDATED",
                "InventoryItem", id, null, null);
        return mapper.toResponse(item);
    }
}

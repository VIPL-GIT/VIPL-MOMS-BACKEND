package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import java.util.UUID;

/** Business operations for Item master data. */
public interface InventoryItemService {

    InventoryItemResponse create(InventoryItemRequest request);

    InventoryItemResponse get(UUID id);

    InventoryItemResponse update(UUID id, InventoryItemRequest request);

    PageResponse<InventoryItemResponse> list(ItemCategory category, MasterStatus status, String q, int page, int size, String sort);

    InventoryItemResponse changeStatus(UUID id, InventoryItemStatusRequest request);

    /** Permanently deletes an inactive, unused inventory item; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}

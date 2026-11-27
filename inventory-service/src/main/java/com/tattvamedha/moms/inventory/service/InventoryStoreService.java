package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryStoreResponse;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import java.util.UUID;

/** Business operations for Store master data. */
public interface InventoryStoreService {

    InventoryStoreResponse create(InventoryStoreRequest request);

    InventoryStoreResponse get(UUID id);

    InventoryStoreResponse update(UUID id, InventoryStoreRequest request);

    PageResponse<InventoryStoreResponse> list(MasterStatus status, String q, int page, int size, String sort);

    InventoryStoreResponse changeStatus(UUID id, InventoryStoreStatusRequest request);

    /** Permanently deletes an inactive, unused store; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}

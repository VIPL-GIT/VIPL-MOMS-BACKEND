package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.SupplierRequest;
import com.tattvamedha.moms.inventory.dto.request.SupplierStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.SupplierResponse;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import java.util.UUID;

/** Business operations for Supplier master data. */
public interface SupplierService {

    SupplierResponse create(SupplierRequest request);

    SupplierResponse get(UUID id);

    SupplierResponse update(UUID id, SupplierRequest request);

    PageResponse<SupplierResponse> list(MasterStatus status, String q, int page, int size, String sort);

    SupplierResponse changeStatus(UUID id, SupplierStatusRequest request);

    /** Permanently deletes an inactive, unused supplier; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}

package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.AssetRequest;
import com.tattvamedha.moms.inventory.dto.request.AssetStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.AssetResponse;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
import java.util.UUID;

/** Business operations for Asset master data. */
public interface AssetService {

    AssetResponse create(AssetRequest request);

    AssetResponse get(UUID id);

    AssetResponse update(UUID id, AssetRequest request);

    PageResponse<AssetResponse> list(UUID departmentId, AssetStatus status, String q, int page, int size, String sort);

    AssetResponse changeStatus(UUID id, AssetStatusRequest request);
}

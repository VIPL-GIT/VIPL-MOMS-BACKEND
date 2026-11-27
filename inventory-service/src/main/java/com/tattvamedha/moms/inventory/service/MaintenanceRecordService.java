package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.MaintenanceRecordRequest;

import com.tattvamedha.moms.inventory.dto.response.MaintenanceRecordResponse;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;
import java.util.UUID;

/** Business operations for Maintenance record master data. */
public interface MaintenanceRecordService {

    MaintenanceRecordResponse create(MaintenanceRecordRequest request);

    MaintenanceRecordResponse get(UUID id);

    MaintenanceRecordResponse update(UUID id, MaintenanceRecordRequest request);

    PageResponse<MaintenanceRecordResponse> list(UUID assetId, MaintenanceType maintenanceType, String q, int page, int size, String sort);
}

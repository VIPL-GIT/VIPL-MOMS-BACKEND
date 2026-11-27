package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.MaintenanceRecordRequest;

import com.tattvamedha.moms.inventory.dto.response.MaintenanceRecordResponse;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;
import com.tattvamedha.moms.inventory.service.MaintenanceRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/maintenance")
@Tag(name = "Maintenance record")
@RequiredArgsConstructor
public class MaintenanceRecordController {

    private final MaintenanceRecordService service;

    @PostMapping
    @Operation(summary = "Create maintenance record")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ResponseEntity<ApiResponse<MaintenanceRecordResponse>> create(@Valid @RequestBody MaintenanceRecordRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("MAINTENANCE_RECORD_CREATED", "Maintenance record created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get maintenance record")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<MaintenanceRecordResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update maintenance record")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<MaintenanceRecordResponse> update(@PathVariable UUID id, @Valid @RequestBody MaintenanceRecordRequest request) {
        return ApiResponse.ok("MAINTENANCE_RECORD_UPDATED", "Maintenance record updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search maintenance record records")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<PageResponse<MaintenanceRecordResponse>> list(
            @RequestParam(required = false) UUID assetId,
            @RequestParam(required = false) MaintenanceType maintenanceType,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(assetId, maintenanceType, q, page, size, sort));
    }
}

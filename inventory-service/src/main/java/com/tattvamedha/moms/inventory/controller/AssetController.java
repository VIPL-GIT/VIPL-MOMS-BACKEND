package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.AssetRequest;
import com.tattvamedha.moms.inventory.dto.request.AssetStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.AssetResponse;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
import com.tattvamedha.moms.inventory.service.AssetService;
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
@RequestMapping("/api/v1/inventory/assets")
@Tag(name = "Asset")
@RequiredArgsConstructor
public class AssetController {

    private final AssetService service;

    @PostMapping
    @Operation(summary = "Create asset")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ResponseEntity<ApiResponse<AssetResponse>> create(@Valid @RequestBody AssetRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("ASSET_CREATED", "Asset created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get asset")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<AssetResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update asset")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<AssetResponse> update(@PathVariable UUID id, @Valid @RequestBody AssetRequest request) {
        return ApiResponse.ok("ASSET_UPDATED", "Asset updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search asset records")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<PageResponse<AssetResponse>> list(
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) AssetStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(departmentId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change asset status")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<AssetResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody AssetStatusRequest request) {
        return ApiResponse.ok("ASSET_STATUS_CHANGED", "Asset status updated", service.changeStatus(id, request));
    }
}

package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryStoreResponse;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.service.InventoryStoreService;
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
@RequestMapping("/api/v1/inventory/stores")
@Tag(name = "Store")
@RequiredArgsConstructor
public class InventoryStoreController {

    private final InventoryStoreService service;

    @PostMapping
    @Operation(summary = "Create store")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ResponseEntity<ApiResponse<InventoryStoreResponse>> create(@Valid @RequestBody InventoryStoreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("INVENTORY_STORE_CREATED", "Store created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get store")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<InventoryStoreResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update store")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryStoreResponse> update(@PathVariable UUID id, @Valid @RequestBody InventoryStoreRequest request) {
        return ApiResponse.ok("INVENTORY_STORE_UPDATED", "Store updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search store records")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<PageResponse<InventoryStoreResponse>> list(
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change store status")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryStoreResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody InventoryStoreStatusRequest request) {
        return ApiResponse.ok("INVENTORY_STORE_STATUS_CHANGED", "Store status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused store")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("INVENTORY_STORE_DELETED", "Store deleted successfully.", null);
    }
}

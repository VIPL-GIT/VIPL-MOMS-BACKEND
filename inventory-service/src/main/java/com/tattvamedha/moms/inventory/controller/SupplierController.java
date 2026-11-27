package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.SupplierRequest;
import com.tattvamedha.moms.inventory.dto.request.SupplierStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.SupplierResponse;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.service.SupplierService;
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
@RequestMapping("/api/v1/inventory/suppliers")
@Tag(name = "Supplier")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierService service;

    @PostMapping
    @Operation(summary = "Create supplier")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ResponseEntity<ApiResponse<SupplierResponse>> create(@Valid @RequestBody SupplierRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SUPPLIER_CREATED", "Supplier created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get supplier")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<SupplierResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update supplier")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<SupplierResponse> update(@PathVariable UUID id, @Valid @RequestBody SupplierRequest request) {
        return ApiResponse.ok("SUPPLIER_UPDATED", "Supplier updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search supplier records")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<PageResponse<SupplierResponse>> list(
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change supplier status")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<SupplierResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody SupplierStatusRequest request) {
        return ApiResponse.ok("SUPPLIER_STATUS_CHANGED", "Supplier status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused supplier")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("SUPPLIER_DELETED", "Supplier deleted successfully.", null);
    }
}

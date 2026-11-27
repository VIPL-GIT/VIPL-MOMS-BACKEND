package com.tattvamedha.moms.pharmacy.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreRequest;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreStatusRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyStoreResponse;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;
import com.tattvamedha.moms.pharmacy.service.PharmacyStoreService;
import com.tattvamedha.moms.pharmacy.service.PharmacyStoreDeletionService;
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
@RequestMapping("/api/v1/pharmacy/stores")
@Tag(name = "Pharmacy store")
@RequiredArgsConstructor
public class PharmacyStoreController {

    private final PharmacyStoreService service;
    private final PharmacyStoreDeletionService deletions;

    @PostMapping
    @Operation(summary = "Create pharmacy store")
    @PreAuthorize("hasAuthority('pharmacy.store.manage')")
    public ResponseEntity<ApiResponse<PharmacyStoreResponse>> create(@Valid @RequestBody PharmacyStoreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PHARMACY_STORE_CREATED", "Pharmacy store created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get pharmacy store")
    @PreAuthorize("hasAnyAuthority('pharmacy.read', 'internal.service')")
    public ApiResponse<PharmacyStoreResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update pharmacy store")
    @PreAuthorize("hasAuthority('pharmacy.store.manage')")
    public ApiResponse<PharmacyStoreResponse> update(@PathVariable UUID id, @Valid @RequestBody PharmacyStoreRequest request) {
        return ApiResponse.ok("PHARMACY_STORE_UPDATED", "Pharmacy store updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search pharmacy store records")
    @PreAuthorize("hasAnyAuthority('pharmacy.read', 'internal.service')")
    public ApiResponse<PageResponse<PharmacyStoreResponse>> list(
            @RequestParam(required = false) StoreType storeType,
            @RequestParam(required = false) StoreStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(storeType, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change pharmacy store status")
    @PreAuthorize("hasAuthority('pharmacy.store.manage')")
    public ApiResponse<PharmacyStoreResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody PharmacyStoreStatusRequest request) {
        return ApiResponse.ok("PHARMACY_STORE_STATUS_CHANGED", "Pharmacy store status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive pharmacy store that never held stock")
    @PreAuthorize("hasAuthority('pharmacy.store.delete')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        deletions.deleteStore(id);
        return ApiResponse.ok("PHARMACY_STORE_DELETED", "Pharmacy store deleted", null);
    }
}

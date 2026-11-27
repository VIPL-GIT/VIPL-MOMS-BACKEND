package com.tattvamedha.moms.pharmacy.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.request.StockPolicyRequest;

import com.tattvamedha.moms.pharmacy.dto.response.StockPolicyResponse;

import com.tattvamedha.moms.pharmacy.service.StockPolicyService;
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
@RequestMapping("/api/v1/pharmacy/stock-policies")
@Tag(name = "Reorder policy")
@RequiredArgsConstructor
public class StockPolicyController {

    private final StockPolicyService service;

    @PostMapping
    @Operation(summary = "Create reorder policy")
    @PreAuthorize("hasAuthority('pharmacy.store.manage')")
    public ResponseEntity<ApiResponse<StockPolicyResponse>> create(@Valid @RequestBody StockPolicyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("STOCK_POLICY_CREATED", "Reorder policy created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get reorder policy")
    @PreAuthorize("hasAnyAuthority('pharmacy.read', 'internal.service')")
    public ApiResponse<StockPolicyResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update reorder policy")
    @PreAuthorize("hasAuthority('pharmacy.store.manage')")
    public ApiResponse<StockPolicyResponse> update(@PathVariable UUID id, @Valid @RequestBody StockPolicyRequest request) {
        return ApiResponse.ok("STOCK_POLICY_UPDATED", "Reorder policy updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search reorder policy records")
    @PreAuthorize("hasAnyAuthority('pharmacy.read', 'internal.service')")
    public ApiResponse<PageResponse<StockPolicyResponse>> list(
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) UUID medicineId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(storeId, medicineId, q, page, size, sort));
    }
}

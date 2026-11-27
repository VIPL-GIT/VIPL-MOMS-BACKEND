package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.PriceListEntryResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;
import com.tattvamedha.moms.servicecatalog.service.PriceListEntryService;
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
@RequestMapping("/api/v1/healthcare-services/prices")
@Tag(name = "Tariff price")
@RequiredArgsConstructor
public class PriceListEntryController {

    private final PriceListEntryService service;

    @PostMapping
    @Operation(summary = "Create tariff price")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ResponseEntity<ApiResponse<PriceListEntryResponse>> create(@Valid @RequestBody PriceListEntryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PRICE_LIST_ENTRY_CREATED", "Tariff price created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get tariff price")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PriceListEntryResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update tariff price")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<PriceListEntryResponse> update(@PathVariable UUID id, @Valid @RequestBody PriceListEntryRequest request) {
        return ApiResponse.ok("PRICE_LIST_ENTRY_UPDATED", "Tariff price updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search tariff price records")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PageResponse<PriceListEntryResponse>> list(
            @RequestParam(required = false) UUID serviceId,
            @RequestParam(required = false) TariffClass tariffClass,
            @RequestParam(required = false) CatalogStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(serviceId, tariffClass, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change tariff price status")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<PriceListEntryResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody PriceListEntryStatusRequest request) {
        return ApiResponse.ok("PRICE_LIST_ENTRY_STATUS_CHANGED", "Tariff price status updated", service.changeStatus(id, request));
    }
}

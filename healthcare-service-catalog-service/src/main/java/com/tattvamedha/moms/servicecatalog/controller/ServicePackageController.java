package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.service.ServicePackageService;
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
@RequestMapping("/api/v1/healthcare-services/packages")
@Tag(name = "Service package")
@RequiredArgsConstructor
public class ServicePackageController {

    private final ServicePackageService service;

    @PostMapping
    @Operation(summary = "Create service package")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ResponseEntity<ApiResponse<ServicePackageResponse>> create(@Valid @RequestBody ServicePackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SERVICE_PACKAGE_CREATED", "Service package created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get service package")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<ServicePackageResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update service package")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<ServicePackageResponse> update(@PathVariable UUID id, @Valid @RequestBody ServicePackageRequest request) {
        return ApiResponse.ok("SERVICE_PACKAGE_UPDATED", "Service package updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search service package records")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PageResponse<ServicePackageResponse>> list(
            @RequestParam(required = false) CatalogStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change service package status")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<ServicePackageResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ServicePackageStatusRequest request) {
        return ApiResponse.ok("SERVICE_PACKAGE_STATUS_CHANGED", "Service package status updated", service.changeStatus(id, request));
    }
}

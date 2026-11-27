package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServiceCategoryResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.service.ServiceCategoryService;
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
@RequestMapping("/api/v1/healthcare-services/categories")
@Tag(name = "Service category")
@RequiredArgsConstructor
public class ServiceCategoryController {

    private final ServiceCategoryService service;

    @PostMapping
    @Operation(summary = "Create service category")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ResponseEntity<ApiResponse<ServiceCategoryResponse>> create(@Valid @RequestBody ServiceCategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SERVICE_CATEGORY_CREATED", "Service category created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get service category")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<ServiceCategoryResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update service category")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<ServiceCategoryResponse> update(@PathVariable UUID id, @Valid @RequestBody ServiceCategoryRequest request) {
        return ApiResponse.ok("SERVICE_CATEGORY_UPDATED", "Service category updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search service category records")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PageResponse<ServiceCategoryResponse>> list(
            @RequestParam(required = false) CatalogStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change service category status")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<ServiceCategoryResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ServiceCategoryStatusRequest request) {
        return ApiResponse.ok("SERVICE_CATEGORY_STATUS_CHANGED", "Service category status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused service category")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("SERVICE_CATEGORY_DELETED", "Service category deleted successfully.", null);
    }
}

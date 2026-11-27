package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageItemRequest;

import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageItemResponse;

import com.tattvamedha.moms.servicecatalog.service.ServicePackageItemService;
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
@RequestMapping("/api/v1/healthcare-services/package-items")
@Tag(name = "Package item")
@RequiredArgsConstructor
public class ServicePackageItemController {

    private final ServicePackageItemService service;

    @PostMapping
    @Operation(summary = "Create package item")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ResponseEntity<ApiResponse<ServicePackageItemResponse>> create(@Valid @RequestBody ServicePackageItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SERVICE_PACKAGE_ITEM_CREATED", "Package item created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get package item")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<ServicePackageItemResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update package item")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<ServicePackageItemResponse> update(@PathVariable UUID id, @Valid @RequestBody ServicePackageItemRequest request) {
        return ApiResponse.ok("SERVICE_PACKAGE_ITEM_UPDATED", "Package item updated successfully", service.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove package item")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("SERVICE_PACKAGE_ITEM_DELETED", "Package item removed", null);
    }

    @GetMapping
    @Operation(summary = "Search package item records")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PageResponse<ServicePackageItemResponse>> list(
            @RequestParam(required = false) UUID servicePackageId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(servicePackageId, q, page, size, sort));
    }
}

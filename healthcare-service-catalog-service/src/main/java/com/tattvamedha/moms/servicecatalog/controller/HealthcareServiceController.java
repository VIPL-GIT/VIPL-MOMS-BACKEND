package com.tattvamedha.moms.servicecatalog.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.HealthcareServiceResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
import com.tattvamedha.moms.servicecatalog.service.HealthcareServiceService;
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
@RequestMapping("/api/v1/healthcare-services/services")
@Tag(name = "Healthcare service")
@RequiredArgsConstructor
public class HealthcareServiceController {

    private final HealthcareServiceService service;

    @PostMapping
    @Operation(summary = "Create healthcare service")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ResponseEntity<ApiResponse<HealthcareServiceResponse>> create(@Valid @RequestBody HealthcareServiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("HEALTHCARE_SERVICE_CREATED", "Healthcare service created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get healthcare service")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<HealthcareServiceResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update healthcare service")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<HealthcareServiceResponse> update(@PathVariable UUID id, @Valid @RequestBody HealthcareServiceRequest request) {
        return ApiResponse.ok("HEALTHCARE_SERVICE_UPDATED", "Healthcare service updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search healthcare service records")
    @PreAuthorize("hasAnyAuthority('healthcare.service.read', 'internal.service')")
    public ApiResponse<PageResponse<HealthcareServiceResponse>> list(
            @RequestParam(required = false) ServiceType serviceType,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) CatalogStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(serviceType, categoryId, departmentId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change healthcare service status")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<HealthcareServiceResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody HealthcareServiceStatusRequest request) {
        return ApiResponse.ok("HEALTHCARE_SERVICE_STATUS_CHANGED", "Healthcare service status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused healthcare service")
    @PreAuthorize("hasAuthority('healthcare.service.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("HEALTHCARE_SERVICE_DELETED", "Healthcare service deleted successfully.", null);
    }
}

package com.tattvamedha.moms.integration.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemRequest;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemStatusRequest;
import com.tattvamedha.moms.integration.dto.response.ExternalSystemResponse;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;
import com.tattvamedha.moms.integration.service.ExternalSystemService;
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
@RequestMapping("/api/v1/integrations/systems")
@Tag(name = "External system")
@RequiredArgsConstructor
public class ExternalSystemController {

    private final ExternalSystemService service;

    @PostMapping
    @Operation(summary = "Create external system")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ResponseEntity<ApiResponse<ExternalSystemResponse>> create(@Valid @RequestBody ExternalSystemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("EXTERNAL_SYSTEM_CREATED", "External system created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get external system")
    @PreAuthorize("hasAnyAuthority('integration.read', 'internal.service')")
    public ApiResponse<ExternalSystemResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update external system")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ApiResponse<ExternalSystemResponse> update(@PathVariable UUID id, @Valid @RequestBody ExternalSystemRequest request) {
        return ApiResponse.ok("EXTERNAL_SYSTEM_UPDATED", "External system updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search external system records")
    @PreAuthorize("hasAnyAuthority('integration.read', 'internal.service')")
    public ApiResponse<PageResponse<ExternalSystemResponse>> list(
            @RequestParam(required = false) SystemType systemType,
            @RequestParam(required = false) IntegrationStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(systemType, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change external system status")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ApiResponse<ExternalSystemResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ExternalSystemStatusRequest request) {
        return ApiResponse.ok("EXTERNAL_SYSTEM_STATUS_CHANGED", "External system status updated", service.changeStatus(id, request));
    }
}

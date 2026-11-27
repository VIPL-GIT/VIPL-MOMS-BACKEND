package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.dto.request.WardStatusRequest;
import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
import com.tattvamedha.moms.admission.service.WardService;
import com.tattvamedha.moms.admission.service.WardDeletionService;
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
@RequestMapping("/api/v1/admissions/wards")
@Tag(name = "Ward")
@RequiredArgsConstructor
public class WardController {

    private final WardService service;
    private final WardDeletionService deletions;

    @PostMapping
    @Operation(summary = "Create ward")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ResponseEntity<ApiResponse<WardResponse>> create(@Valid @RequestBody WardRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("WARD_CREATED", "Ward created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get ward")
    @PreAuthorize("hasAnyAuthority('admission.read', 'internal.service')")
    public ApiResponse<WardResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update ward")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ApiResponse<WardResponse> update(@PathVariable UUID id, @Valid @RequestBody WardRequest request) {
        return ApiResponse.ok("WARD_UPDATED", "Ward updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search ward records")
    @PreAuthorize("hasAnyAuthority('admission.read', 'internal.service')")
    public ApiResponse<PageResponse<WardResponse>> list(
            @RequestParam(required = false) WardType wardType,
            @RequestParam(required = false) WardStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(wardType, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change ward status")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ApiResponse<WardResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody WardStatusRequest request) {
        return ApiResponse.ok("WARD_STATUS_CHANGED", "Ward status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive ward that never had a patient")
    @PreAuthorize("hasAuthority('admission.ward.delete')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        deletions.deleteWard(id);
        return ApiResponse.ok("WARD_DELETED", "Ward deleted", null);
    }
}

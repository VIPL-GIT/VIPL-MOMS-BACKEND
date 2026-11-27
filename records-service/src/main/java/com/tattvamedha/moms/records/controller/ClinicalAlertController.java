package com.tattvamedha.moms.records.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.service.ClinicalAlertService;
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
@RequestMapping("/api/v1/records/alerts")
@Tag(name = "Clinical alert")
@RequiredArgsConstructor
public class ClinicalAlertController {

    private final ClinicalAlertService service;

    @PostMapping
    @Operation(summary = "Create clinical alert")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<ClinicalAlertResponse>> create(@Valid @RequestBody ClinicalAlertRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("CLINICAL_ALERT_CREATED", "Clinical alert created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get clinical alert")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<ClinicalAlertResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update clinical alert")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ClinicalAlertResponse> update(@PathVariable UUID id, @Valid @RequestBody ClinicalAlertRequest request) {
        return ApiResponse.ok("CLINICAL_ALERT_UPDATED", "Clinical alert updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search clinical alert records")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<PageResponse<ClinicalAlertResponse>> list(
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) AlertType alertType,
            @RequestParam(required = false) RecordStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(patientId, alertType, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change clinical alert status")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ClinicalAlertResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ClinicalAlertStatusRequest request) {
        return ApiResponse.ok("CLINICAL_ALERT_STATUS_CHANGED", "Clinical alert status updated", service.changeStatus(id, request));
    }
}

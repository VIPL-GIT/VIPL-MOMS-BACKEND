package com.tattvamedha.moms.records.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.PatientAllergyRequest;
import com.tattvamedha.moms.records.dto.request.PatientAllergyStatusRequest;
import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.service.PatientAllergyService;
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
@RequestMapping("/api/v1/records/allergies")
@Tag(name = "Allergy")
@RequiredArgsConstructor
public class PatientAllergyController {

    private final PatientAllergyService service;

    @PostMapping
    @Operation(summary = "Create allergy")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<PatientAllergyResponse>> create(@Valid @RequestBody PatientAllergyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PATIENT_ALLERGY_CREATED", "Allergy created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get allergy")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<PatientAllergyResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update allergy")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<PatientAllergyResponse> update(@PathVariable UUID id, @Valid @RequestBody PatientAllergyRequest request) {
        return ApiResponse.ok("PATIENT_ALLERGY_UPDATED", "Allergy updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search allergy records")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<PageResponse<PatientAllergyResponse>> list(
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) AllergyCategory category,
            @RequestParam(required = false) RecordStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(patientId, category, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change allergy status")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<PatientAllergyResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody PatientAllergyStatusRequest request) {
        return ApiResponse.ok("PATIENT_ALLERGY_STATUS_CHANGED", "Allergy status updated", service.changeStatus(id, request));
    }
}

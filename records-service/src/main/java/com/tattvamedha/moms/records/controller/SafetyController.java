package com.tattvamedha.moms.records.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckRequest;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckResult;
import com.tattvamedha.moms.records.dto.RecordsDtos.NewDocumentVersionRequest;
import com.tattvamedha.moms.records.dto.RecordsDtos.PatientSafetySummary;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.service.AllergySafetyService;
import com.tattvamedha.moms.records.service.DocumentVersionService;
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
@RequestMapping("/api/v1/records")
@Tag(name = "Patient safety")
@RequiredArgsConstructor
public class SafetyController {

    private final AllergySafetyService safety;
    private final DocumentVersionService versions;

    @GetMapping("/patients/{patientId}/safety-summary")
    @Operation(summary = "Allergies, alerts and active problems shown when a clinician opens the patient")
    @PreAuthorize("hasAnyAuthority('records.read', 'treatment.read', 'pharmacy.read', 'internal.service')")
    public ApiResponse<PatientSafetySummary> summary(@PathVariable UUID patientId) {
        return ApiResponse.ok(safety.safetySummary(patientId));
    }

    @PostMapping("/internal/allergy-check")
    @Operation(summary = "Allergy safety check for prescribing (internal)")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AllergyCheckResult> allergyCheck(@Valid @RequestBody AllergyCheckRequest request) {
        return ApiResponse.ok(safety.check(request));
    }

    @PostMapping("/documents/{documentId}/versions")
    @Operation(summary = "Upload a corrected version; the previous version is retained")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<ClinicalDocumentResponse>> newVersion(@PathVariable UUID documentId,
                                                                           @Valid @RequestBody NewDocumentVersionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("DOCUMENT_VERSION_CREATED", "New document version saved", versions.newVersion(documentId, request)));
    }
}

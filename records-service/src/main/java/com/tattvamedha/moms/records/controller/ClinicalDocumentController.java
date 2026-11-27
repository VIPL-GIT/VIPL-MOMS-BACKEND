package com.tattvamedha.moms.records.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.service.ClinicalDocumentService;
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
@RequestMapping("/api/v1/records/documents")
@Tag(name = "Clinical document")
@RequiredArgsConstructor
public class ClinicalDocumentController {

    private final ClinicalDocumentService service;

    @PostMapping
    @Operation(summary = "Create clinical document")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<ClinicalDocumentResponse>> create(@Valid @RequestBody ClinicalDocumentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("CLINICAL_DOCUMENT_CREATED", "Clinical document created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get clinical document")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<ClinicalDocumentResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update clinical document")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ClinicalDocumentResponse> update(@PathVariable UUID id, @Valid @RequestBody ClinicalDocumentRequest request) {
        return ApiResponse.ok("CLINICAL_DOCUMENT_UPDATED", "Clinical document updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search clinical document records")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<PageResponse<ClinicalDocumentResponse>> list(
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) DocumentType documentType,
            @RequestParam(required = false) UUID encounterId,
            @RequestParam(required = false) RecordStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(patientId, documentType, encounterId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change clinical document status")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ClinicalDocumentResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ClinicalDocumentStatusRequest request) {
        return ApiResponse.ok("CLINICAL_DOCUMENT_STATUS_CHANGED", "Clinical document status updated", service.changeStatus(id, request));
    }
}

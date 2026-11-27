package com.tattvamedha.moms.radiology.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationRequest;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationStatusRequest;
import com.tattvamedha.moms.radiology.dto.response.ImagingExaminationResponse;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import com.tattvamedha.moms.radiology.service.ImagingExaminationService;
import com.tattvamedha.moms.radiology.service.RadiologyMasterDeletionService;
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
@RequestMapping("/api/v1/radiology/examinations")
@Tag(name = "Imaging examination")
@RequiredArgsConstructor
public class ImagingExaminationController {

    private final ImagingExaminationService service;
    private final RadiologyMasterDeletionService deletions;

    @PostMapping
    @Operation(summary = "Create imaging examination")
    @PreAuthorize("hasAuthority('radiology.master.manage')")
    public ResponseEntity<ApiResponse<ImagingExaminationResponse>> create(@Valid @RequestBody ImagingExaminationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("IMAGING_EXAMINATION_CREATED", "Imaging examination created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get imaging examination")
    @PreAuthorize("hasAnyAuthority('radiology.read', 'internal.service')")
    public ApiResponse<ImagingExaminationResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update imaging examination")
    @PreAuthorize("hasAuthority('radiology.master.manage')")
    public ApiResponse<ImagingExaminationResponse> update(@PathVariable UUID id, @Valid @RequestBody ImagingExaminationRequest request) {
        return ApiResponse.ok("IMAGING_EXAMINATION_UPDATED", "Imaging examination updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search imaging examination records")
    @PreAuthorize("hasAnyAuthority('radiology.read', 'internal.service')")
    public ApiResponse<PageResponse<ImagingExaminationResponse>> list(
            @RequestParam(required = false) Modality modality,
            @RequestParam(required = false) UUID serviceId,
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(modality, serviceId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change imaging examination status")
    @PreAuthorize("hasAuthority('radiology.master.manage')")
    public ApiResponse<ImagingExaminationResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ImagingExaminationStatusRequest request) {
        return ApiResponse.ok("IMAGING_EXAMINATION_STATUS_CHANGED", "Imaging examination status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, never-ordered imaging examination")
    @PreAuthorize("hasAuthority('radiology.master.delete')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        deletions.deleteExamination(id);
        return ApiResponse.ok("IMAGING_EXAMINATION_DELETED", "Imaging examination deleted", null);
    }
}

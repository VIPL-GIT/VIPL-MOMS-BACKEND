package com.tattvamedha.moms.laboratory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.service.LabTestParameterService;
import com.tattvamedha.moms.laboratory.service.LaboratoryMasterDeletionService;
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
@RequestMapping("/api/v1/laboratory/parameters")
@Tag(name = "Test parameter")
@RequiredArgsConstructor
public class LabTestParameterController {

    private final LabTestParameterService service;
    private final LaboratoryMasterDeletionService deletions;

    @PostMapping
    @Operation(summary = "Create test parameter")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ResponseEntity<ApiResponse<LabTestParameterResponse>> create(@Valid @RequestBody LabTestParameterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("LAB_TEST_PARAMETER_CREATED", "Test parameter created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get test parameter")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'internal.service')")
    public ApiResponse<LabTestParameterResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update test parameter")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ApiResponse<LabTestParameterResponse> update(@PathVariable UUID id, @Valid @RequestBody LabTestParameterRequest request) {
        return ApiResponse.ok("LAB_TEST_PARAMETER_UPDATED", "Test parameter updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search test parameter records")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'internal.service')")
    public ApiResponse<PageResponse<LabTestParameterResponse>> list(
            @RequestParam(required = false) UUID testDefinitionId,
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(testDefinitionId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change test parameter status")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ApiResponse<LabTestParameterResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody LabTestParameterStatusRequest request) {
        return ApiResponse.ok("LAB_TEST_PARAMETER_STATUS_CHANGED", "Test parameter status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused laboratory parameter")
    @PreAuthorize("hasAuthority('laboratory.master.delete')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        deletions.deleteParameter(id);
        return ApiResponse.ok("LAB_PARAMETER_DELETED", "Laboratory parameter deleted", null);
    }
}

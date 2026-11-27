package com.tattvamedha.moms.laboratory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestDefinitionResponse;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.service.LabTestDefinitionService;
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
@RequestMapping("/api/v1/laboratory/tests")
@Tag(name = "Lab test")
@RequiredArgsConstructor
public class LabTestDefinitionController {

    private final LabTestDefinitionService service;
    private final LaboratoryMasterDeletionService deletions;

    @PostMapping
    @Operation(summary = "Create lab test")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ResponseEntity<ApiResponse<LabTestDefinitionResponse>> create(@Valid @RequestBody LabTestDefinitionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("LAB_TEST_DEFINITION_CREATED", "Lab test created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get lab test")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'internal.service')")
    public ApiResponse<LabTestDefinitionResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update lab test")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ApiResponse<LabTestDefinitionResponse> update(@PathVariable UUID id, @Valid @RequestBody LabTestDefinitionRequest request) {
        return ApiResponse.ok("LAB_TEST_DEFINITION_UPDATED", "Lab test updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search lab test records")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'internal.service')")
    public ApiResponse<PageResponse<LabTestDefinitionResponse>> list(
            @RequestParam(required = false) LabSection section,
            @RequestParam(required = false) UUID serviceId,
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(section, serviceId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change lab test status")
    @PreAuthorize("hasAuthority('laboratory.master.manage')")
    public ApiResponse<LabTestDefinitionResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody LabTestDefinitionStatusRequest request) {
        return ApiResponse.ok("LAB_TEST_DEFINITION_STATUS_CHANGED", "Lab test status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused laboratory test")
    @PreAuthorize("hasAuthority('laboratory.master.delete')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        deletions.deleteTest(id);
        return ApiResponse.ok("LAB_TEST_DELETED", "Laboratory test deleted", null);
    }
}

package com.tattvamedha.moms.records.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryRequest;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryStatusRequest;
import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.service.ProblemListEntryService;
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
@RequestMapping("/api/v1/records/problems")
@Tag(name = "Problem")
@RequiredArgsConstructor
public class ProblemListEntryController {

    private final ProblemListEntryService service;

    @PostMapping
    @Operation(summary = "Create problem")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<ProblemListEntryResponse>> create(@Valid @RequestBody ProblemListEntryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PROBLEM_LIST_ENTRY_CREATED", "Problem created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get problem")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<ProblemListEntryResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update problem")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ProblemListEntryResponse> update(@PathVariable UUID id, @Valid @RequestBody ProblemListEntryRequest request) {
        return ApiResponse.ok("PROBLEM_LIST_ENTRY_UPDATED", "Problem updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search problem records")
    @PreAuthorize("hasAnyAuthority('records.read', 'internal.service')")
    public ApiResponse<PageResponse<ProblemListEntryResponse>> list(
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) RecordStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(patientId, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change problem status")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<ProblemListEntryResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody ProblemListEntryStatusRequest request) {
        return ApiResponse.ok("PROBLEM_LIST_ENTRY_STATUS_CHANGED", "Problem status updated", service.changeStatus(id, request));
    }
}

package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.CompleteSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PreOpChecklistRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ReasonRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ScheduleSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.response.SurgeryBookingResponse;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;
import com.tattvamedha.moms.treatment.service.SurgeryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/treatments/surgeries")
@Tag(name = "Operation theatre")
@RequiredArgsConstructor
public class SurgeryController {

    private static final String MANAGE = "hasAuthority('treatment.surgery.manage')";

    private final SurgeryService service;

    @PostMapping
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<SurgeryBookingResponse>> schedule(@Valid @RequestBody ScheduleSurgeryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SURGERY_SCHEDULED", "Surgery scheduled", service.schedule(request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'treatment.surgery.manage')")
    public ApiResponse<SurgeryBookingResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('treatment.read', 'treatment.surgery.manage')")
    public ApiResponse<PageResponse<SurgeryBookingResponse>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String theatreName, @RequestParam(required = false) SurgeryStatus status,
            @RequestParam(required = false) UUID patientId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(date, theatreName, status, patientId, page, size));
    }

    @PostMapping("/{id}/pre-op")
    @PreAuthorize(MANAGE)
    public ApiResponse<SurgeryBookingResponse> preOp(@PathVariable UUID id, @Valid @RequestBody PreOpChecklistRequest request) {
        return ApiResponse.ok("SURGERY_PRE_OP_UPDATED", "Pre-operative checklist updated", service.preOpClearance(id, request));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize(MANAGE)
    public ApiResponse<SurgeryBookingResponse> start(@PathVariable UUID id) {
        return ApiResponse.ok("SURGERY_STARTED", "Surgery started", service.start(id));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize(MANAGE)
    public ApiResponse<SurgeryBookingResponse> complete(@PathVariable UUID id, @Valid @RequestBody CompleteSurgeryRequest request) {
        return ApiResponse.ok("SURGERY_COMPLETED", "Surgery completed", service.complete(id, request));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(MANAGE)
    public ApiResponse<SurgeryBookingResponse> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("SURGERY_CANCELLED", "Surgery cancelled", service.cancel(id, request.reason()));
    }
}

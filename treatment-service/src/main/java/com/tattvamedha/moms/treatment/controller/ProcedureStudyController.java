package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.AttachmentRequest;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.Counts;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.PerformRequest;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.ProcedureStudyView;
import com.tattvamedha.moms.treatment.dto.ProcedureDtos.ReportRequest;
import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import com.tattvamedha.moms.treatment.service.impl.ProcedureStudyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Procedure worklist (ECG first): perform → interpret → verify and release. */
@RestController
@RequestMapping("/api/v1/treatments")
@Tag(name = "Procedures and ECG")
@RequiredArgsConstructor
public class ProcedureStudyController {

    private static final String READ = "hasAnyAuthority('treatment.read', 'procedure.perform', 'procedure.report', 'procedure.verify')";
    private final ProcedureStudyService service;

    @GetMapping("/procedures")
    @Operation(summary = "Procedure worklist; without a status, everything not yet released")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<ProcedureStudyView>> worklist(@RequestParam(required = false) ProcedureStudyStatus status,
                                                                  @RequestParam(required = false) String q,
                                                                  @RequestParam(defaultValue = "0") int page,
                                                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.worklist(status, q, page, size));
    }

    @GetMapping("/procedures/counts")
    @PreAuthorize(READ)
    public ApiResponse<Counts> counts() {
        return ApiResponse.ok(service.counts());
    }

    @GetMapping("/procedures/{id}")
    @PreAuthorize(READ)
    public ApiResponse<ProcedureStudyView> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/patients/{patientId}/procedures")
    @Operation(summary = "A patient's procedures at this hospital; reports appear once verified")
    @PreAuthorize(READ)
    public ApiResponse<List<ProcedureStudyView>> forPatient(@PathVariable UUID patientId) {
        return ApiResponse.ok(service.forPatient(patientId));
    }

    @PostMapping("/procedures/{id}/perform")
    @PreAuthorize("hasAuthority('procedure.perform')")
    public ApiResponse<ProcedureStudyView> perform(@PathVariable UUID id, @Valid @RequestBody(required = false) PerformRequest request) {
        return ApiResponse.ok("PROCEDURE_PERFORMED", "Procedure recorded as performed. It now waits for interpretation.", service.perform(id, request));
    }

    @PostMapping("/procedures/{id}/report")
    @PreAuthorize("hasAuthority('procedure.report')")
    public ApiResponse<ProcedureStudyView> report(@PathVariable UUID id, @Valid @RequestBody ReportRequest request) {
        return ApiResponse.ok("PROCEDURE_REPORTED", "Report saved. It now awaits verification by another clinician.", service.report(id, request));
    }

    @PostMapping("/procedures/{id}/verify")
    @PreAuthorize("hasAuthority('procedure.verify')")
    public ApiResponse<ProcedureStudyView> verify(@PathVariable UUID id) {
        return ApiResponse.ok("PROCEDURE_VERIFIED", "Report verified and released to the ordering doctor and the patient.", service.verify(id));
    }

    @PostMapping("/procedures/{id}/attachments")
    @PreAuthorize("hasAnyAuthority('procedure.perform', 'procedure.report', 'procedure.verify')")
    public ApiResponse<Void> attach(@PathVariable UUID id, @Valid @RequestBody AttachmentRequest request) {
        service.addAttachment(id, request.fileId());
        return ApiResponse.ok("PROCEDURE_ATTACHMENT_ADDED", "File attached", null);
    }

    @DeleteMapping("/procedures/{id}/attachments/{fileId}")
    @PreAuthorize("hasAnyAuthority('procedure.perform', 'procedure.report', 'procedure.verify')")
    public ApiResponse<Void> detach(@PathVariable UUID id, @PathVariable UUID fileId) {
        service.removeAttachment(id, fileId);
        return ApiResponse.ok("PROCEDURE_ATTACHMENT_REMOVED", "File removed", null);
    }
}

package com.tattvamedha.moms.laboratory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.LabDtos.EnterResultsRequest;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingCancellation;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingOrder;
import com.tattvamedha.moms.laboratory.dto.LabDtos.LabReport;
import com.tattvamedha.moms.laboratory.dto.LabDtos.ReasonRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;
import com.tattvamedha.moms.laboratory.service.LabWorkflowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/laboratory")
@Tag(name = "Laboratory workflow")
@RequiredArgsConstructor
public class LabWorkflowController {

    private final LabWorkflowService service;
    private final com.tattvamedha.moms.laboratory.service.impl.LabAttachmentService attachments;

    @GetMapping("/orders")
    @Operation(summary = "Laboratory worklist")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'laboratory.sample.collect', 'laboratory.result.enter')")
    public ApiResponse<PageResponse<LabOrderResponse>> worklist(@RequestParam(required = false) LabOrderStatus status,
                                                                @RequestParam(required = false) Priority priority,
                                                                @RequestParam(required = false) LabSection section,
                                                                @RequestParam(required = false) UUID patientId,
                                                                @RequestParam(required = false) String q,
                                                                @RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.worklist(status, priority, section, patientId, q, page, size));
    }

    @PostMapping("/orders/{id}/collect")
    @PreAuthorize("hasAuthority('laboratory.sample.collect')")
    public ApiResponse<LabOrderResponse> collect(@PathVariable UUID id) {
        return ApiResponse.ok("LAB_SAMPLE_COLLECTED", "Sample collected", service.collectSample(id));
    }

    @PostMapping("/orders/{id}/receive")
    @PreAuthorize("hasAuthority('laboratory.result.enter')")
    public ApiResponse<LabOrderResponse> receive(@PathVariable UUID id) {
        return ApiResponse.ok("LAB_SAMPLE_RECEIVED", "Sample received in laboratory", service.receiveSample(id));
    }

    @PostMapping("/orders/{id}/reject-sample")
    @PreAuthorize("hasAuthority('laboratory.result.enter')")
    public ApiResponse<LabOrderResponse> reject(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("LAB_SAMPLE_REJECTED", "Sample rejected; recollection required", service.rejectSample(id, request.reason()));
    }

    @PostMapping("/orders/{id}/results")
    @PreAuthorize("hasAuthority('laboratory.result.enter')")
    public ApiResponse<LabReport> results(@PathVariable UUID id, @Valid @RequestBody EnterResultsRequest request) {
        return ApiResponse.ok("LAB_RESULTS_ENTERED", "Results saved; awaiting verification", service.enterResults(id, request));
    }

    @PostMapping("/orders/{id}/verify")
    @Operation(summary = "Verify and release results (four-eyes)")
    @PreAuthorize("hasAuthority('laboratory.result.verify')")
    public ApiResponse<LabReport> verify(@PathVariable UUID id) {
        return ApiResponse.ok("LAB_RESULTS_VERIFIED", "Results verified and released", service.verify(id));
    }

    @GetMapping("/patients/{patientId}/reports")
    @Operation(summary = "A patient's laboratory investigations (patient record), newest first")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'treatment.read')")
    public ApiResponse<PageResponse<LabOrderResponse>> patientReports(@PathVariable UUID patientId,
                                                                      @RequestParam(defaultValue = "0") int page,
                                                                      @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.patientHistory(patientId, page, size));
    }

    @GetMapping("/orders/{id}/result-form")
    @Operation(summary = "Result-entry form: the order with its test's active parameters")
    @PreAuthorize("hasAnyAuthority('laboratory.result.enter', 'laboratory.result.verify')")
    public ApiResponse<LabWorkflowService.ResultForm> resultForm(@PathVariable UUID id) {
        return ApiResponse.ok(service.resultForm(id));
    }

    @GetMapping("/orders/{id}/report")
    @Operation(summary = "Report; unverified results are visible to laboratory staff only")
    @PreAuthorize("hasAnyAuthority('laboratory.read', 'treatment.read', 'internal.service')")
    public ApiResponse<LabReport> report(@PathVariable UUID id) {
        return ApiResponse.ok(service.report(id));
    }

    public record AttachmentRequest(@jakarta.validation.constraints.NotNull(message = "Choose the file to attach") UUID fileId) {
    }

    @PostMapping("/orders/{id}/attachments")
    @PreAuthorize("hasAnyAuthority('laboratory.result.enter', 'laboratory.result.verify')")
    public ApiResponse<Void> addAttachment(@PathVariable UUID id, @jakarta.validation.Valid @RequestBody AttachmentRequest request) {
        attachments.add(id, request.fileId());
        return ApiResponse.ok("LAB_ATTACHMENT_ADDED", "File attached", null);
    }

    @DeleteMapping("/orders/{id}/attachments/{fileId}")
    @PreAuthorize("hasAnyAuthority('laboratory.result.enter', 'laboratory.result.verify')")
    public ApiResponse<Void> removeAttachment(@PathVariable UUID id, @PathVariable UUID fileId) {
        attachments.remove(id, fileId);
        return ApiResponse.ok("LAB_ATTACHMENT_REMOVED", "File removed", null);
    }

    @PostMapping("/internal/orders")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> incoming(@Valid @RequestBody IncomingOrder order, @RequestHeader("Idempotency-Key") String key) {
        service.receiveOrder(order, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/orders/cancel")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> cancel(@Valid @RequestBody IncomingCancellation cancellation, @RequestHeader("Idempotency-Key") String key) {
        service.cancelFromClinic(cancellation, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}

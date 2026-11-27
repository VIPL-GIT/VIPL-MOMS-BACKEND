package com.tattvamedha.moms.radiology.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.radiology.dto.response.ImagingOrderResponse;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import com.tattvamedha.moms.radiology.entity.enums.Priority;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService.IncomingCancellation;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService.IncomingOrder;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService.PerformRequest;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService.ReportRequest;
import com.tattvamedha.moms.radiology.service.ImagingWorkflowService.ScheduleRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/radiology")
@Tag(name = "Radiology workflow")
@RequiredArgsConstructor
public class ImagingWorkflowController {

    private final ImagingWorkflowService service;

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('radiology.read')")
    public ApiResponse<PageResponse<ImagingOrderResponse>> worklist(@RequestParam(required = false) ImagingStatus status,
                                                                    @RequestParam(required = false) Priority priority,
                                                                    @RequestParam(required = false) Modality modality,
                                                                    @RequestParam(required = false) UUID patientId,
                                                                    @RequestParam(required = false) String q,
                                                                    @RequestParam(defaultValue = "0") int page,
                                                                    @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.worklist(status, priority, modality, patientId, q, page, size));
    }

    /** A patient's imaging reports for the patient record (newest first). */
    @GetMapping("/patients/{patientId}/reports")
    @PreAuthorize("hasAnyAuthority('radiology.read', 'treatment.read')")
    public ApiResponse<PageResponse<ImagingOrderResponse>> patientReports(@PathVariable UUID patientId,
                                                                          @RequestParam(defaultValue = "0") int page,
                                                                          @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.patientHistory(patientId, page, size));
    }

    @GetMapping("/orders/{id}")
    @PreAuthorize("hasAnyAuthority('radiology.read', 'treatment.read')")
    public ApiResponse<ImagingOrderResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/orders/{id}/schedule")
    @PreAuthorize("hasAuthority('radiology.study.perform')")
    public ApiResponse<ImagingOrderResponse> schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleRequest request) {
        return ApiResponse.ok("IMAGING_SCHEDULED", "Examination scheduled", service.schedule(id, request));
    }

    @PostMapping("/orders/{id}/start")
    @PreAuthorize("hasAuthority('radiology.study.perform')")
    public ApiResponse<ImagingOrderResponse> start(@PathVariable UUID id) {
        return ApiResponse.ok("IMAGING_STARTED", "Examination started", service.start(id));
    }

    @PostMapping("/orders/{id}/perform")
    @PreAuthorize("hasAuthority('radiology.study.perform')")
    public ApiResponse<ImagingOrderResponse> perform(@PathVariable UUID id, @Valid @RequestBody PerformRequest request) {
        return ApiResponse.ok("IMAGING_PERFORMED", "Examination performed", service.perform(id, request));
    }

    @PostMapping("/orders/{id}/report")
    @PreAuthorize("hasAuthority('radiology.report.write')")
    public ApiResponse<ImagingOrderResponse> report(@PathVariable UUID id, @Valid @RequestBody ReportRequest request) {
        return ApiResponse.ok("IMAGING_REPORTED", "Report saved; awaiting verification", service.report(id, request));
    }

    @PostMapping("/orders/{id}/verify")
    @PreAuthorize("hasAuthority('radiology.report.verify')")
    public ApiResponse<ImagingOrderResponse> verify(@PathVariable UUID id) {
        return ApiResponse.ok("IMAGING_VERIFIED", "Report verified and released", service.verify(id));
    }

    @PostMapping("/orders/{id}/amend")
    @PreAuthorize("hasAuthority('radiology.report.verify')")
    public ApiResponse<ImagingOrderResponse> amend(@PathVariable UUID id, @Valid @RequestBody ImagingWorkflowService.AmendRequest request) {
        return ApiResponse.ok("IMAGING_REPORT_AMENDED", "Report amended; the previous version is kept", service.amend(id, request));
    }

    @GetMapping("/orders/{id}/amendments")
    @PreAuthorize("hasAnyAuthority('radiology.read', 'treatment.read')")
    public ApiResponse<java.util.List<ImagingWorkflowService.Amendment>> amendments(@PathVariable UUID id) {
        return ApiResponse.ok(service.amendments(id));
    }

    @PostMapping("/orders/{id}/attachments")
    @PreAuthorize("hasAnyAuthority('radiology.study.perform', 'radiology.report.write', 'radiology.report.verify')")
    public ApiResponse<Void> addAttachment(@PathVariable UUID id, @Valid @RequestBody ImagingWorkflowService.AttachmentRequest request) {
        service.addAttachment(id, request);
        return ApiResponse.ok("IMAGING_ATTACHMENT_ADDED", "File attached", null);
    }

    @DeleteMapping("/orders/{id}/attachments/{fileId}")
    @PreAuthorize("hasAnyAuthority('radiology.study.perform', 'radiology.report.write', 'radiology.report.verify')")
    public ApiResponse<Void> removeAttachment(@PathVariable UUID id, @PathVariable UUID fileId) {
        service.removeAttachment(id, fileId);
        return ApiResponse.ok("IMAGING_ATTACHMENT_REMOVED", "File removed", null);
    }

    @PostMapping("/internal/orders")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> incoming(@Valid @RequestBody IncomingOrder order, @RequestHeader("Idempotency-Key") String key) {
        service.receive(order, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/orders/cancel")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> cancel(@Valid @RequestBody IncomingCancellation cancellation, @RequestHeader("Idempotency-Key") String key) {
        service.cancelFromClinic(cancellation, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}

package com.tattvamedha.moms.records.external;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.records.external.ExternalReportService.ErrorRequest;
import com.tattvamedha.moms.records.external.ExternalReportService.Report;
import com.tattvamedha.moms.records.external.ExternalReportService.Review;
import com.tattvamedha.moms.records.external.ExternalReportService.ReviewRequest;
import com.tattvamedha.moms.records.external.ExternalReportService.SubmitRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Outside diagnostic reports: patient app ({@code /me}) and the patient record (staff). */
@RestController
public class ExternalReportController {

    private final ExternalReportService service;

    public ExternalReportController(ExternalReportService service) {
        this.service = service;
    }

    // ------------------------------------------------------------------ MOMS Patient app

    @GetMapping("/api/v1/records/me/external-reports")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<Report>> mine(@RequestParam(required = false) UUID patientId) {
        return ApiResponse.ok(service.mine(patientId));
    }

    @PostMapping("/api/v1/records/me/external-reports")
    @PreAuthorize("hasAuthority('patient.self.upload')")
    public ResponseEntity<ApiResponse<Report>> submit(@Valid @RequestBody SubmitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("EXTERNAL_REPORT_UPLOADED",
                "External medical report uploaded successfully.", service.submitAsPatient(request)));
    }

    // ------------------------------------------------------------------ staff (patient record)

    @GetMapping("/api/v1/records/external-reports")
    @PreAuthorize("hasAnyAuthority('records.read', 'treatment.read')")
    public ApiResponse<List<Report>> forPatient(@RequestParam UUID patientId) {
        return ApiResponse.ok(service.forPatient(patientId));
    }

    @PostMapping("/api/v1/records/external-reports")
    @PreAuthorize("hasAuthority('records.manage')")
    public ResponseEntity<ApiResponse<Report>> record(@Valid @RequestBody SubmitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("EXTERNAL_REPORT_RECORDED",
                "External medical report added to the patient's record.", service.recordAsStaff(request)));
    }

    @GetMapping("/api/v1/records/external-reports/{id}/reviews")
    @PreAuthorize("hasAnyAuthority('records.read', 'treatment.read')")
    public ApiResponse<List<Review>> reviews(@PathVariable UUID id) {
        return ApiResponse.ok(service.reviews(id));
    }

    /** A doctor's review note (optionally linked to a consultation of the same patient). */
    @PostMapping("/api/v1/records/external-reports/{id}/reviews")
    @PreAuthorize("hasAuthority('treatment.read') and hasAnyAuthority('treatment.encounter.manage', 'records.manage')")
    public ResponseEntity<ApiResponse<Review>> review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("EXTERNAL_REPORT_REVIEWED",
                "Review note saved. The report stays marked as patient-uploaded.", service.review(id, request)));
    }

    @PostMapping("/api/v1/records/external-reports/{id}/entered-in-error")
    @PreAuthorize("hasAuthority('records.manage')")
    public ApiResponse<Report> enteredInError(@PathVariable UUID id, @Valid @RequestBody ErrorRequest request) {
        return ApiResponse.ok("EXTERNAL_REPORT_ENTERED_IN_ERROR", "The report is marked as entered in error. The original file is kept.",
                service.markEnteredInError(id, request));
    }
}

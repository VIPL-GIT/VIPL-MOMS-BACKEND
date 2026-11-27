package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.admission.dto.NursingDtos.AccessDecision;
import com.tattvamedha.moms.admission.dto.NursingDtos.AcknowledgeRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.CancelRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.CoverageRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.CoverageView;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverView;
import com.tattvamedha.moms.admission.dto.NursingDtos.MyCoverage;
import com.tattvamedha.moms.admission.dto.NursingDtos.ScanRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.ScanResult;
import com.tattvamedha.moms.admission.dto.NursingDtos.StaffingOverview;
import com.tattvamedha.moms.admission.dto.NursingDtos.WardPatient;
import com.tattvamedha.moms.admission.dto.NursingDtos.WristbandRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.WristbandView;
import com.tattvamedha.moms.admission.service.NursingService;
import com.tattvamedha.moms.admission.service.WristbandService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Ward-based nursing: roster and coverage, my shift and ward patients, wristbands and scanning, handover. */
@RestController
@RequestMapping("/api/v1/admissions")
@Tag(name = "Ward nursing")
@RequiredArgsConstructor
public class NursingController {

    private static final String CARE = "hasAnyAuthority('admission.nursing.manage', 'treatment.medication.administer')";
    private static final String STAFFING = "hasAnyAuthority('nursing.coverage.manage', 'nursing.supervise')";

    private final NursingService nursing;
    private final WristbandService wristbands;
    private final ScopeResolver scopes;

    // ------------------------------------------------------------------ roster

    @GetMapping("/nursing/coverage")
    @Operation(summary = "Nursing roster for a period (including cancelled entries, as history)")
    @PreAuthorize(STAFFING)
    public ApiResponse<List<CoverageView>> roster(@RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
                                                  @RequestParam(required = false) UUID staffId, @RequestParam(required = false) UUID wardId) {
        return ApiResponse.ok(nursing.roster(from, to, staffId, wardId));
    }

    @PostMapping("/nursing/coverage")
    @Operation(summary = "Schedule nursing coverage (optionally repeated on following days)")
    @PreAuthorize("hasAuthority('nursing.coverage.manage')")
    public ResponseEntity<ApiResponse<List<CoverageView>>> schedule(@Valid @RequestBody CoverageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("NURSING_COVERAGE_SCHEDULED", "Nursing coverage scheduled.", nursing.schedule(request)));
    }

    @PostMapping("/nursing/coverage/{id}/cancel")
    @Operation(summary = "Cancel a roster entry that has not ended")
    @PreAuthorize("hasAuthority('nursing.coverage.manage')")
    public ApiResponse<CoverageView> cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
        return ApiResponse.ok("NURSING_COVERAGE_CANCELLED", "Roster entry cancelled.", nursing.cancelCoverage(id, request.reason()));
    }

    @GetMapping("/nursing/staffing")
    @Operation(summary = "Ward staffing now: on duty, gaps, handovers waiting, task counts")
    @PreAuthorize(STAFFING)
    public ApiResponse<StaffingOverview> staffing(@RequestParam(required = false) Instant at) {
        return ApiResponse.ok(nursing.staffing(at));
    }

    // ------------------------------------------------------------------ my shift

    @GetMapping("/nursing/me")
    @Operation(summary = "My current and upcoming coverage")
    @PreAuthorize("hasAnyAuthority('admission.read', 'admission.nursing.manage')")
    public ApiResponse<MyCoverage> me() {
        return ApiResponse.ok(nursing.me());
    }

    @GetMapping("/nursing/my-patients")
    @Operation(summary = "Active patients of the wards I cover now")
    @PreAuthorize("hasAnyAuthority('admission.read', 'admission.nursing.manage')")
    public ApiResponse<List<WardPatient>> myPatients(@RequestParam(required = false) UUID wardId) {
        return ApiResponse.ok(nursing.myPatients(wardId));
    }

    // ------------------------------------------------------------------ wristbands

    @GetMapping("/admissions/{admissionId}/wristbands")
    @Operation(summary = "Wristbands of an admission (current first)")
    @PreAuthorize("hasAuthority('admission.read')")
    public ApiResponse<List<WristbandView>> wristbands(@PathVariable UUID admissionId) {
        return ApiResponse.ok(wristbands.forAdmission(admissionId));
    }

    @PostMapping("/admissions/{admissionId}/wristbands")
    @Operation(summary = "Issue a wristband, or replace the current one (reason required)")
    @PreAuthorize("hasAuthority('nursing.wristband.manage')")
    public ResponseEntity<ApiResponse<WristbandView>> issue(@PathVariable UUID admissionId, @Valid @RequestBody(required = false) WristbandRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("WRISTBAND_ISSUED", "Wristband issued.",
                wristbands.issue(admissionId, request == null ? null : request.reason())));
    }

    @PostMapping("/wristbands/{id}/printed")
    @Operation(summary = "Record that the wristband was printed (first print or reprint)")
    @PreAuthorize("hasAuthority('nursing.wristband.manage')")
    public ApiResponse<WristbandView> printed(@PathVariable UUID id) {
        return ApiResponse.ok("WRISTBAND_PRINTED", "Wristband print recorded.", wristbands.printed(id));
    }

    @PostMapping("/wristbands/{id}/revoke")
    @Operation(summary = "Revoke a wristband")
    @PreAuthorize("hasAuthority('nursing.wristband.manage')")
    public ApiResponse<WristbandView> revoke(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
        return ApiResponse.ok("WRISTBAND_REVOKED", "Wristband revoked.", wristbands.revoke(id, request.reason()));
    }

    @PostMapping("/nursing/scan")
    @Operation(summary = "Identify a patient by wristband (or manually, with a reason); checks ward coverage")
    @PreAuthorize(CARE)
    public ApiResponse<ScanResult> scan(@Valid @RequestBody ScanRequest request) {
        return ApiResponse.ok(wristbands.scan(request));
    }

    // ------------------------------------------------------------------ handover

    @GetMapping("/nursing/handovers")
    @Operation(summary = "Recent ward handovers (my wards, or one ward)")
    @PreAuthorize("hasAnyAuthority('admission.nursing.manage', 'nursing.supervise', 'nursing.coverage.manage')")
    public ApiResponse<List<HandoverView>> handovers(@RequestParam(required = false) UUID wardId, @RequestParam(defaultValue = "2") int days) {
        return ApiResponse.ok(nursing.handovers(wardId, days));
    }

    @PostMapping("/nursing/handovers")
    @Operation(summary = "Hand over a ward to the next shift")
    @PreAuthorize("hasAuthority('admission.nursing.manage')")
    public ResponseEntity<ApiResponse<HandoverView>> handOver(@Valid @RequestBody HandoverRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("NURSING_HANDOVER_SUBMITTED", "Handover submitted for the incoming shift.", nursing.handOver(request)));
    }

    @PostMapping("/nursing/handovers/{id}/acknowledge")
    @Operation(summary = "Acknowledge a handover as the incoming nurse")
    @PreAuthorize("hasAuthority('admission.nursing.manage')")
    public ApiResponse<HandoverView> acknowledge(@PathVariable UUID id, @Valid @RequestBody(required = false) AcknowledgeRequest request) {
        return ApiResponse.ok("NURSING_HANDOVER_ACKNOWLEDGED", "Handover acknowledged.", nursing.acknowledge(id, request));
    }

    // ------------------------------------------------------------------ internal (treatment-service)

    @GetMapping("/internal/nursing/access")
    @Operation(summary = "Internal: may this staff member act on this admission now?")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AccessDecision> access(@RequestParam(required = false) UUID staffId, @RequestParam UUID admissionId,
                                              @RequestParam(defaultValue = "false") boolean supervise,
                                              @RequestParam(defaultValue = "false") boolean exempt) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(nursing.accessFor(scope.tenantId(), scope.hospitalId(), staffId, supervise, exempt, admissionId));
    }

    @GetMapping("/internal/nursing/covered-patients")
    @Operation(summary = "Internal: active patients a staff member covers now")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<List<WardPatient>> covered(@RequestParam UUID staffId, @RequestParam(defaultValue = "false") boolean supervise,
                                                  @RequestParam(required = false) UUID wardId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(nursing.coveredPatients(scope.tenantId(), scope.hospitalId(), staffId, supervise, wardId));
    }
}

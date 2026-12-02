package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.admission.dto.AdmissionDtos.WardBedStatusRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AddWardBedRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmissionDetail;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmitRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.AssignDoctorRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedView;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.ClearanceRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.DispositionRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.HousekeepingRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.InitiateDischargeRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.ObservationRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.ReasonRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RegisterEmergencyRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.TransferRequest;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.TriageRequest;
import com.tattvamedha.moms.admission.dto.response.AdmissionResponse;
import com.tattvamedha.moms.admission.dto.response.DoctorRoundResponse;
import com.tattvamedha.moms.admission.dto.response.EmergencyVisitResponse;
import com.tattvamedha.moms.admission.dto.response.NursingObservationResponse;
import com.tattvamedha.moms.admission.dto.response.WardBedResponse;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.service.AdmissionService;
import com.tattvamedha.moms.admission.service.BedManagementService;
import com.tattvamedha.moms.admission.service.EmergencyService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admissions")
@Tag(name = "IPD, beds and emergency")
@RequiredArgsConstructor
public class AdmissionWorkflowController {

    private static final String READ = "hasAnyAuthority('admission.read', 'internal.service')";

    private final AdmissionService admissions;
    private final BedManagementService beds;
    private final EmergencyService emergency;
    private final com.tattvamedha.moms.common.security.ScopeResolver scopes;

    // ------------------------------------------------------------------ beds

    @PostMapping("/ward-beds")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ResponseEntity<ApiResponse<WardBedResponse>> addBed(@Valid @RequestBody AddWardBedRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("WARD_BED_CREATED", "Bed added to ward", beds.addBed(request)));
    }

    @GetMapping("/bed-board")
    @Operation(summary = "Ward bed board (occupancy and readiness); availableOnly for allocation pickers")
    @PreAuthorize(READ)
    public ApiResponse<List<BedView>> board(@RequestParam(required = false) UUID wardId,
                                            @RequestParam(required = false) UUID roomId,
                                            @RequestParam(defaultValue = "false") boolean availableOnly) {
        return ApiResponse.ok(beds.board(wardId, roomId, availableOnly));
    }

    @PostMapping("/ward-beds/sync-locations")
    @Operation(summary = "Refresh bed rooms and locations from the hospital facility register")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ApiResponse<java.util.Map<String, Integer>> syncLocations() {
        int changed = beds.syncLocations(scopes.hospitalScope());
        return ApiResponse.ok("BED_LOCATIONS_REFRESHED", changed == 0 ? "Bed locations are up to date."
                : changed + " bed location(s) updated from the facility register.", java.util.Map.of("updated", changed));
    }

    @PostMapping("/ward-beds/{wardBedId}/housekeeping")
    @PreAuthorize("hasAnyAuthority('admission.housekeeping.update', 'admission.ward.manage')")
    public ApiResponse<WardBedResponse> housekeeping(@PathVariable UUID wardBedId, @Valid @RequestBody HousekeepingRequest request) {
        return ApiResponse.ok("BED_STATUS_UPDATED", "Bed status updated", beds.setHousekeeping(wardBedId, request.status()));
    }

    @PatchMapping("/ward-beds/{wardBedId}/status")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ApiResponse<WardBedResponse> wardBedStatus(@PathVariable UUID wardBedId,
                                                      @Valid @RequestBody WardBedStatusRequest request) {
        return ApiResponse.ok("WARD_BED_UPDATED", "Ward bed updated", beds.setActive(wardBedId, request.active(), request.wardId()));
    }

    @DeleteMapping("/ward-beds/{wardBedId}")
    @PreAuthorize("hasAuthority('admission.ward.manage')")
    public ApiResponse<WardBedResponse> removeWardBed(@PathVariable UUID wardBedId) {
        return ApiResponse.ok("WARD_BED_REMOVED", "Bed removed from ward", beds.setActive(wardBedId, false, null));
    }

    // ------------------------------------------------------------------ admissions

    @PostMapping("/admissions")
    @PreAuthorize("hasAuthority('admission.admit')")
    public ResponseEntity<ApiResponse<AdmissionDetail>> admit(@Valid @RequestBody AdmitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("ADMISSION_CREATED", "Patient admitted", admissions.admit(request)));
    }

    @GetMapping("/admissions")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<AdmissionResponse>> list(@RequestParam(required = false) AdmissionStatus status,
                                                             @RequestParam(required = false) UUID wardId,
                                                             @RequestParam(required = false) UUID patientId,
                                                             @RequestParam(required = false) String q,
                                                             @RequestParam(defaultValue = "false") boolean mine,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(admissions.list(status, wardId, patientId, q, mine, page, size));
    }

    /** Phase 23 (records-service only): the whole admission record for a discharge summary. */
    @GetMapping("/internal/summary-source/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AdmissionDetail> summarySource(@PathVariable UUID id) {
        return ApiResponse.ok(admissions.get(id));
    }

    /** Phase 24 (billing-service only): bed stays for room charges. */
    @GetMapping("/internal/occupancy/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AdmissionService.Occupancy> occupancy(@PathVariable UUID id) {
        return ApiResponse.ok(admissions.occupancy(id));
    }

    @GetMapping("/admissions/{id}")
    @PreAuthorize(READ)
    public ApiResponse<AdmissionDetail> get(@PathVariable UUID id) {
        return ApiResponse.ok(admissions.get(id));
    }

    @PutMapping("/admissions/{id}")
    @Operation(summary = "Correct the details of an admitted patient; every changed field is kept in the change history")
    @PreAuthorize("hasAuthority('admission.update')")
    public ApiResponse<AdmissionDetail> update(@PathVariable UUID id,
                                               @Valid @RequestBody com.tattvamedha.moms.admission.dto.AdmissionDtos.UpdateAdmissionRequest request) {
        return ApiResponse.ok("ADMISSION_UPDATED", "Admission details updated", admissions.update(id, request));
    }

    @PostMapping("/admissions/{id}/transfer")
    @PreAuthorize("hasAuthority('admission.transfer')")
    public ApiResponse<AdmissionDetail> transfer(@PathVariable UUID id, @Valid @RequestBody TransferRequest request) {
        return ApiResponse.ok("PATIENT_TRANSFERRED", "Patient transferred", admissions.transfer(id, request));
    }

    @PostMapping("/admissions/{id}/observations")
    @PreAuthorize("hasAuthority('admission.nursing.manage')")
    public ResponseEntity<ApiResponse<NursingObservationResponse>> observe(@PathVariable UUID id, @Valid @RequestBody ObservationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("OBSERVATION_RECORDED", "Observation recorded", admissions.observe(id, request)));
    }

    @PostMapping("/admissions/round-overview")
    @Operation(summary = "Last round, next review and latest observations for a list of admissions (doctor's ward rounds)")
    @PreAuthorize("hasAuthority('admission.read')")
    public ApiResponse<List<com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundOverview>> roundOverview(
            @Valid @RequestBody com.tattvamedha.moms.admission.dto.AdmissionDtos.AdmissionIdList request) {
        return ApiResponse.ok(admissions.roundOverview(request.admissionIds()));
    }

    @GetMapping("/admissions/rounds/awaiting-my-confirmation")
    @Operation(summary = "Rounds written down for the signed-in doctor that still need their confirmation")
    @PreAuthorize("hasAuthority('treatment.encounter.manage')")
    public ApiResponse<List<com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundAwaitingConfirmation>> roundsAwaitingConfirmation() {
        return ApiResponse.ok(admissions.roundsAwaitingMyConfirmation());
    }

    @PostMapping("/admissions/{id}/rounds/{roundId}/confirm")
    @Operation(summary = "The doctor confirms a round that was written down for them")
    @PreAuthorize("hasAuthority('treatment.encounter.manage')")
    public ApiResponse<AdmissionDetail> confirmRound(@PathVariable UUID id, @PathVariable UUID roundId) {
        return ApiResponse.ok("ROUND_CONFIRMED", "Round confirmed", admissions.confirmRound(id, roundId));
    }

    @PostMapping("/admissions/{id}/rounds/{roundId}/addenda")
    @Operation(summary = "Add a correction or addition to a round (the round itself is never edited)")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'admission.round.record_for_doctor')")
    public ApiResponse<AdmissionDetail> roundAddendum(@PathVariable UUID id, @PathVariable UUID roundId,
                                                      @Valid @RequestBody com.tattvamedha.moms.admission.dto.AdmissionDtos.RoundAddendumRequest request) {
        return ApiResponse.ok("ROUND_ADDENDUM_ADDED", "Addendum added", admissions.addRoundAddendum(id, roundId, request.note()));
    }

    @PostMapping("/admissions/{id}/rounds")
    @Operation(summary = "Record a ward round: the doctor who saw the patient, when, findings and instructions")
    @PreAuthorize("hasAnyAuthority('treatment.encounter.manage', 'admission.round.record_for_doctor')")
    public ResponseEntity<ApiResponse<DoctorRoundResponse>> round(@PathVariable UUID id, @Valid @RequestBody RoundRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("ROUND_RECORDED", "Doctor round recorded", admissions.round(id, request)));
    }

    @PostMapping("/admissions/{id}/discharge/initiate")
    @PreAuthorize("hasAuthority('admission.discharge')")
    public ApiResponse<AdmissionDetail> initiateDischarge(@PathVariable UUID id, @Valid @RequestBody InitiateDischargeRequest request) {
        return ApiResponse.ok("DISCHARGE_INITIATED", "Discharge initiated", admissions.initiateDischarge(id, request));
    }

    @PostMapping("/admissions/{id}/discharge/clearances")
    @PreAuthorize("hasAnyAuthority('admission.nursing.manage', 'pharmacy.dispense')")
    public ApiResponse<AdmissionDetail> clearance(@PathVariable UUID id, @Valid @RequestBody ClearanceRequest request) {
        return ApiResponse.ok("CLEARANCE_RECORDED", "Clearance recorded", admissions.clearance(id, request.clearance()));
    }

    @PostMapping("/admissions/{id}/discharge/complete")
    @Operation(summary = "Complete discharge: verifies clearances and billing, releases the bed to housekeeping")
    @PreAuthorize("hasAuthority('admission.discharge')")
    public ApiResponse<AdmissionDetail> completeDischarge(@PathVariable UUID id) {
        return ApiResponse.ok("PATIENT_DISCHARGED", "Patient discharged", admissions.completeDischarge(id));
    }

    @PostMapping("/admissions/{id}/cancel")
    @PreAuthorize("hasAuthority('admission.admit')")
    public ApiResponse<AdmissionDetail> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("ADMISSION_CANCELLED", "Admission cancelled", admissions.cancel(id, request.reason()));
    }

    // ------------------------------------------------------------------ emergency

    @PostMapping("/emergency")
    @PreAuthorize("hasAuthority('emergency.manage')")
    public ResponseEntity<ApiResponse<EmergencyVisitResponse>> registerEmergency(@Valid @RequestBody RegisterEmergencyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("EMERGENCY_VISIT_CREATED", "Emergency visit registered", emergency.register(request)));
    }

    @GetMapping("/emergency/board")
    @PreAuthorize("hasAnyAuthority('emergency.manage', 'admission.read')")
    public ApiResponse<List<EmergencyVisitResponse>> board() {
        return ApiResponse.ok(emergency.board());
    }

    @GetMapping("/emergency/{id}")
    @PreAuthorize("hasAnyAuthority('emergency.manage', 'admission.read')")
    public ApiResponse<EmergencyVisitResponse> emergencyVisit(@PathVariable UUID id) {
        return ApiResponse.ok(emergency.get(id));
    }

    @PostMapping("/emergency/{id}/triage")
    @PreAuthorize("hasAuthority('emergency.manage')")
    public ApiResponse<EmergencyVisitResponse> triage(@PathVariable UUID id, @Valid @RequestBody TriageRequest request) {
        return ApiResponse.ok("EMERGENCY_TRIAGED", "Triage recorded", emergency.triage(id, request));
    }

    @PostMapping("/emergency/{id}/assign-doctor")
    @PreAuthorize("hasAuthority('emergency.manage')")
    public ApiResponse<EmergencyVisitResponse> assign(@PathVariable UUID id, @Valid @RequestBody AssignDoctorRequest request) {
        return ApiResponse.ok("EMERGENCY_DOCTOR_ASSIGNED", "Doctor assigned", emergency.assignDoctor(id, request));
    }

    @PostMapping("/emergency/{id}/disposition")
    @PreAuthorize("hasAuthority('emergency.manage')")
    public ApiResponse<EmergencyVisitResponse> disposition(@PathVariable UUID id, @Valid @RequestBody DispositionRequest request) {
        return ApiResponse.ok("EMERGENCY_DISPOSITION_RECORDED", "Disposition recorded", emergency.disposition(id, request));
    }
}

package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.AmendmentRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ClinicalNotesRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DispenseEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.EncounterDetail;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OpenEncounterRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OrderStatusEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PlaceOrderRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescribeRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescriptionView;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ReasonRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.VitalSignsRequest;
import com.tattvamedha.moms.treatment.dto.request.ReferralRequest;
import com.tattvamedha.moms.treatment.dto.request.TreatmentPlanRequest;
import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;
import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterNoteRevisionResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import com.tattvamedha.moms.treatment.service.EncounterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/treatments")
@Tag(name = "Encounters")
@RequiredArgsConstructor
public class EncounterController {

    private static final String READ = "hasAnyAuthority('treatment.read', 'internal.service')";
    private static final String DOCUMENT = "hasAuthority('treatment.encounter.manage')";

    private final EncounterService service;

    @PostMapping("/encounters")
    @Operation(summary = "Open an encounter (from an appointment, admission, emergency or walk-in)")
    @PreAuthorize("hasAuthority('treatment.encounter.create')")
    public ResponseEntity<ApiResponse<EncounterResponse>> open(@Valid @RequestBody OpenEncounterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("ENCOUNTER_CREATED", "Encounter started", service.open(request)));
    }

    @GetMapping("/encounters/{id}")
    @Operation(summary = "Full encounter: notes, vitals, diagnoses, orders, prescriptions, plans, referrals")
    @PreAuthorize(READ)
    public ApiResponse<EncounterDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(service.detail(id));
    }

    @GetMapping("/encounters")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<EncounterResponse>> list(
            @RequestParam(required = false) UUID patientId, @RequestParam(required = false) UUID doctorId,
            @RequestParam(required = false) EncounterStatus status, @RequestParam(required = false) EncounterType encounterType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(patientId, doctorId, status, encounterType, date, q, page, size, sort));
    }

    @PutMapping("/encounters/{id}/notes")
    @PreAuthorize(DOCUMENT)
    public ApiResponse<EncounterResponse> notes(@PathVariable UUID id, @Valid @RequestBody ClinicalNotesRequest request) {
        return ApiResponse.ok("ENCOUNTER_NOTES_SAVED", "Clinical notes saved", service.updateNotes(id, request));
    }

    @PostMapping("/encounters/{id}/amendments")
    @Operation(summary = "Amend a completed encounter (reason required; prior text retained)")
    @PreAuthorize("hasAuthority('treatment.encounter.amend')")
    public ApiResponse<EncounterResponse> amend(@PathVariable UUID id, @Valid @RequestBody AmendmentRequest request) {
        return ApiResponse.ok("ENCOUNTER_AMENDED", "Amendment recorded", service.amend(id, request));
    }

    @GetMapping("/encounters/{id}/revisions")
    @PreAuthorize(READ)
    public ApiResponse<List<EncounterNoteRevisionResponse>> revisions(@PathVariable UUID id) {
        return ApiResponse.ok(service.revisions(id));
    }

    @PostMapping("/encounters/{id}/vitals")
    @PreAuthorize("hasAnyAuthority('treatment.vitals.record', 'treatment.encounter.manage')")
    public ResponseEntity<ApiResponse<VitalSignResponse>> vitals(@PathVariable UUID id, @Valid @RequestBody VitalSignsRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("VITALS_RECORDED", "Vital signs recorded", service.recordVitals(id, request)));
    }

    @PostMapping("/encounters/{id}/diagnoses")
    @PreAuthorize("hasAuthority('treatment.diagnosis.enter')")
    public ResponseEntity<ApiResponse<DiagnosisResponse>> diagnosis(@PathVariable UUID id, @Valid @RequestBody DiagnosisRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("DIAGNOSIS_RECORDED", "Diagnosis recorded", service.addDiagnosis(id, request)));
    }

    @PostMapping("/encounters/{id}/diagnoses/{diagnosisId}/amendments")
    @Operation(summary = "Amend a diagnosis of a completed encounter (reason required; the original is kept as SUPERSEDED)")
    @PreAuthorize("hasAuthority('treatment.encounter.amend')")
    public ApiResponse<DiagnosisResponse> amendDiagnosis(@PathVariable UUID id, @PathVariable UUID diagnosisId,
            @Valid @RequestBody com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisAmendmentRequest request) {
        return ApiResponse.ok("DIAGNOSIS_AMENDED", "Diagnosis amended; the original is kept in the record",
                service.amendDiagnosis(id, diagnosisId, request));
    }

    @PostMapping("/encounters/{id}/diagnoses/{diagnosisId}/entered-in-error")
    @PreAuthorize("hasAuthority('treatment.diagnosis.enter')")
    public ApiResponse<DiagnosisResponse> diagnosisError(@PathVariable UUID id, @PathVariable UUID diagnosisId) {
        return ApiResponse.ok("DIAGNOSIS_ENTERED_IN_ERROR", "Diagnosis marked as entered in error", service.markDiagnosisInError(id, diagnosisId));
    }

    @PostMapping("/encounters/{id}/orders")
    @PreAuthorize("hasAuthority('treatment.order.create')")
    public ResponseEntity<ApiResponse<ClinicalOrderResponse>> order(@PathVariable UUID id, @Valid @RequestBody PlaceOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("CLINICAL_ORDER_CREATED", "Order placed", service.placeOrder(id, request)));
    }

    @PostMapping("/encounters/{id}/packages")
    @Operation(summary = "Order a diagnostic package: each laboratory, imaging and procedure component becomes its own order")
    @PreAuthorize("hasAuthority('treatment.order.create')")
    public org.springframework.http.ResponseEntity<ApiResponse<com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderResult>> orderPackage(
            @PathVariable UUID id, @Valid @RequestBody com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderRequest request) {
        var result = service.orderPackage(id, request);
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.CREATED).body(ApiResponse.created(
                "DIAGNOSTIC_PACKAGE_ORDERED", result.orders().size() + " order(s) placed from " + result.packageName() + ".", result));
    }

    @PostMapping("/encounters/{id}/orders/{orderId}/cancel")
    @PreAuthorize("hasAuthority('treatment.order.create')")
    public ApiResponse<ClinicalOrderResponse> cancelOrder(@PathVariable UUID id, @PathVariable UUID orderId,
                                                          @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("CLINICAL_ORDER_CANCELLED", "Order cancelled", service.cancelOrder(id, orderId, request.reason()));
    }

    @PostMapping("/encounters/{id}/orders/{orderId}/complete")
    @Operation(summary = "Complete a procedure / nursing / diet order")
    @PreAuthorize("hasAnyAuthority('treatment.order.create', 'treatment.vitals.record')")
    public ApiResponse<ClinicalOrderResponse> completeOrder(@PathVariable UUID id, @PathVariable UUID orderId,
                                                            @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("CLINICAL_ORDER_COMPLETED", "Order completed", service.completeProcedureOrder(id, orderId, request.reason()));
    }

    @PostMapping("/encounters/{id}/prescriptions")
    @Operation(summary = "Issue a prescription (formulary-validated, allergy-checked)")
    @PreAuthorize("hasAuthority('treatment.prescribe')")
    public ResponseEntity<ApiResponse<PrescriptionView>> prescribe(@PathVariable UUID id, @Valid @RequestBody PrescribeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PRESCRIPTION_CREATED", "Prescription issued", service.prescribe(id, request)));
    }

    @GetMapping("/prescriptions/{prescriptionId}")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'pharmacy.read', 'internal.service')")
    public ApiResponse<PrescriptionView> prescription(@PathVariable UUID prescriptionId) {
        return ApiResponse.ok(service.prescription(prescriptionId));
    }

    @PostMapping("/prescriptions/{prescriptionId}/cancel")
    @PreAuthorize("hasAuthority('treatment.prescribe')")
    public ApiResponse<PrescriptionView> cancelPrescription(@PathVariable UUID prescriptionId, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("PRESCRIPTION_CANCELLED", "Prescription cancelled", service.cancelPrescription(prescriptionId, request.reason()));
    }

    @PostMapping("/encounters/{id}/plans")
    @PreAuthorize(DOCUMENT)
    public ResponseEntity<ApiResponse<TreatmentPlanResponse>> plan(@PathVariable UUID id, @Valid @RequestBody TreatmentPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("TREATMENT_PLAN_CREATED", "Treatment plan added", service.addPlan(id, request)));
    }

    @PostMapping("/encounters/{id}/referrals")
    @PreAuthorize(DOCUMENT)
    public ResponseEntity<ApiResponse<ReferralResponse>> refer(@PathVariable UUID id, @Valid @RequestBody ReferralRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("REFERRAL_CREATED", "Referral created", service.refer(id, request)));
    }

    @PostMapping("/encounters/{id}/complete")
    @PreAuthorize("hasAuthority('treatment.encounter.complete')")
    public ApiResponse<EncounterResponse> complete(@PathVariable UUID id) {
        return ApiResponse.ok("ENCOUNTER_COMPLETED", "Encounter completed", service.complete(id));
    }

    @PostMapping("/encounters/{id}/cancel")
    @PreAuthorize("hasAuthority('treatment.encounter.complete')")
    public ApiResponse<EncounterResponse> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("ENCOUNTER_CANCELLED", "Encounter cancelled", service.cancel(id, request.reason()));
    }

    // ------------------------------------------------------------------ internal events

    @PostMapping("/internal/order-status")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> orderStatus(@Valid @RequestBody OrderStatusEvent event, @RequestHeader("Idempotency-Key") String key) {
        service.onOrderStatus(event, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/dispensed")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> dispensed(@Valid @RequestBody DispenseEvent event, @RequestHeader("Idempotency-Key") String key) {
        service.onDispensed(event, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}

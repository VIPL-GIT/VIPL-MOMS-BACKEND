package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.AdmissionCare;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.AdmissionIds;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.DoseTaskView;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.HoldRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionEventRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionView;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.OpenCare;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.RecordDoseRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.StartInfusionRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.TaskCounts;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.Worklist;
import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;
import com.tattvamedha.moms.treatment.service.impl.ClinicalFollowThroughService;
import com.tattvamedha.moms.treatment.service.impl.NursingCareService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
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

/** Ward nursing queue from doctor orders: scheduled doses, infusions, holds; plus internal summaries for admissions. */
@RestController
@RequestMapping("/api/v1/treatments")
@Tag(name = "Ward nursing care")
@RequiredArgsConstructor
public class NursingCareController {

    private static final String ADMINISTER = "hasAuthority('treatment.medication.administer')";

    private final NursingCareService care;
    private final ClinicalFollowThroughService followThrough;
    private final ScopeResolver scopes;
    /** Phase 25: open consultation requests close with the admission. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.careteam.ConsultationService consultations;

    @GetMapping("/nursing/worklist")
    @Operation(summary = "My ward queue: patients of the wards I cover now, with due doses, infusions and alerts")
    @PreAuthorize("hasAnyAuthority('admission.nursing.manage', 'treatment.medication.administer', 'nursing.supervise')")
    public ApiResponse<Worklist> worklist(@RequestParam(required = false) UUID wardId) {
        return ApiResponse.ok(care.worklist(wardId));
    }

    @PostMapping("/nursing/dose-tasks/{id}/claim")
    @Operation(summary = "Mark a due dose as being handled by me (expires after 10 minutes)")
    @PreAuthorize(ADMINISTER)
    public ApiResponse<DoseTaskView> claim(@PathVariable UUID id) {
        return ApiResponse.ok(care.claim(id));
    }

    @PostMapping("/nursing/dose-tasks/{id}/release")
    @PreAuthorize(ADMINISTER)
    public ApiResponse<DoseTaskView> release(@PathVariable UUID id) {
        return ApiResponse.ok(care.release(id));
    }

    @PostMapping("/nursing/dose-tasks/{id}/record")
    @Operation(summary = "Record a scheduled dose as given, held, refused or missed (exactly once)")
    @PreAuthorize(ADMINISTER)
    public ApiResponse<DoseTaskView> record(@PathVariable UUID id, @Valid @RequestBody RecordDoseRequest request) {
        DoseTaskView v = care.record(id, request);
        return ApiResponse.ok("DOSE_RECORDED", "Dose recorded as " + v.status().name().toLowerCase() + ".", v);
    }

    @PostMapping("/prescription-items/{itemId}/infusions")
    @Operation(summary = "Start the infusion ordered on this line")
    @PreAuthorize(ADMINISTER)
    public ResponseEntity<ApiResponse<InfusionView>> start(@PathVariable UUID itemId, @Valid @RequestBody StartInfusionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("INFUSION_STARTED", "Infusion started.", care.startInfusion(itemId, request)));
    }

    @PostMapping("/infusions/{id}/events")
    @Operation(summary = "Record a monitoring check, pause, resume, completion or stop")
    @PreAuthorize(ADMINISTER)
    public ApiResponse<InfusionView> event(@PathVariable UUID id, @Valid @RequestBody InfusionEventRequest request) {
        return ApiResponse.ok("INFUSION_UPDATED", "Infusion updated.", care.infusionEvent(id, request));
    }

    @GetMapping("/nursing/admissions/{admissionId}/care")
    @Operation(summary = "Scheduled doses and infusions of an admission, with who recorded each event")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'treatment.medication.administer')")
    public ApiResponse<AdmissionCare> admissionCare(@PathVariable UUID admissionId, @RequestParam(required = false) UUID encounterId) {
        return ApiResponse.ok(care.admissionCare(admissionId, encounterId));
    }

    @PostMapping("/prescriptions/{prescriptionId}/items/{itemId}/hold")
    @Operation(summary = "Hold a medicine: no new doses become due until resumed")
    @PreAuthorize("hasAuthority('treatment.prescribe')")
    public ApiResponse<PrescriptionItemResponse> hold(@PathVariable UUID prescriptionId, @PathVariable UUID itemId,
                                                      @Valid @RequestBody HoldRequest request) {
        return ApiResponse.ok("MEDICINE_HELD", "Medicine on hold.", followThrough.hold(prescriptionId, itemId, request.reason(), false));
    }

    @PostMapping("/prescriptions/{prescriptionId}/items/{itemId}/resume")
    @PreAuthorize("hasAuthority('treatment.prescribe')")
    public ApiResponse<PrescriptionItemResponse> resume(@PathVariable UUID prescriptionId, @PathVariable UUID itemId) {
        return ApiResponse.ok("MEDICINE_RESUMED", "Medicine resumed.", followThrough.hold(prescriptionId, itemId, null, true));
    }

    // ------------------------------------------------------------------ internal (admission-service)

    @PostMapping("/internal/nursing/task-counts")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Map<UUID, TaskCounts>> counts(@Valid @RequestBody AdmissionIds request) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(care.counts(scope.tenantId(), scope.hospitalId(), request.admissionIds()));
    }

    @GetMapping("/internal/nursing/admissions/{admissionId}/open-care")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<OpenCare> openCare(@PathVariable UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(care.openCare(scope.tenantId(), scope.hospitalId(), admissionId));
    }

    @PostMapping("/internal/nursing/admissions/{admissionId}/close")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Integer> close(@PathVariable UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        if (consultations != null) {
            consultations.closeForAdmission(scope, admissionId, "Patient discharged");
        }
        return ApiResponse.ok(care.onAdmissionClosed(scope.tenantId(), scope.hospitalId(), admissionId, "Patient discharged"));
    }
}

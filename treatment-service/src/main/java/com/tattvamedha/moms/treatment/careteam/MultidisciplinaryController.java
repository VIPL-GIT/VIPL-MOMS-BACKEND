package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.ClassificationRequest;
import com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.ProblemEvent;
import com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.ProblemRequest;
import com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.ProblemView;
import com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.StatusRequest;
import com.tattvamedha.moms.treatment.careteam.ConsultationPolicyService.Policy;
import com.tattvamedha.moms.treatment.careteam.ConsultationService.Box;
import com.tattvamedha.moms.treatment.careteam.ConsultationService.CompleteRequest;
import com.tattvamedha.moms.treatment.careteam.ConsultationService.Consultation;
import com.tattvamedha.moms.treatment.careteam.ConsultationService.ConsultationRequest;
import com.tattvamedha.moms.treatment.careteam.ResultReviewService.Investigation;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Phase 25: admission problem list, inpatient specialist consultations, shared investigations and acknowledgment. */
@RestController
@RequestMapping("/api/v1/treatments")
@Tag(name = "Multidisciplinary inpatient care")
@RequiredArgsConstructor
public class MultidisciplinaryController {

    private static final String READ = "hasAnyAuthority('treatment.read', 'treatment.medication.administer')";
    private static final String DOCTOR = "hasAuthority('treatment.encounter.manage')";

    private final AdmissionProblemService problems;
    private final ConsultationService consultations;
    private final ResultReviewService results;
    private final WardRoundOrdering wardRoundOrdering;
    private final ConsultationPolicyService policies;

    // ------------------------------------------------------------------ problems

    @GetMapping("/admissions/{admissionId}/problems")
    @PreAuthorize(READ)
    public ApiResponse<List<ProblemView>> problems(@PathVariable UUID admissionId) {
        return ApiResponse.ok(problems.list(admissionId));
    }

    @GetMapping("/admissions/{admissionId}/problems/history")
    @PreAuthorize(READ)
    public ApiResponse<List<ProblemEvent>> problemHistory(@PathVariable UUID admissionId) {
        return ApiResponse.ok(problems.history(admissionId));
    }

    @PostMapping("/admissions/{admissionId}/problems")
    @PreAuthorize("hasAnyAuthority('treatment.problem.manage', 'treatment.encounter.override')")
    public ResponseEntity<ApiResponse<ProblemView>> addProblem(@PathVariable UUID admissionId, @RequestBody ProblemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("PROBLEM_ADDED", "Problem added.", problems.add(admissionId, request)));
    }

    @PostMapping("/admissions/{admissionId}/problems/{problemId}/status")
    @PreAuthorize("hasAnyAuthority('treatment.problem.manage', 'treatment.encounter.override')")
    public ApiResponse<ProblemView> problemStatus(@PathVariable UUID admissionId, @PathVariable UUID problemId, @RequestBody StatusRequest request) {
        return ApiResponse.ok("PROBLEM_UPDATED", "Problem updated.", problems.changeStatus(admissionId, problemId, request));
    }

    @PostMapping("/admissions/{admissionId}/problems/{problemId}/classification")
    @PreAuthorize("hasAnyAuthority('treatment.problem.manage', 'treatment.encounter.override')")
    public ApiResponse<ProblemView> problemClassification(@PathVariable UUID admissionId, @PathVariable UUID problemId,
                                                          @RequestBody ClassificationRequest request) {
        return ApiResponse.ok("PROBLEM_UPDATED", "Problem updated.", problems.changeClassification(admissionId, problemId, request));
    }

    // ------------------------------------------------------------------ consultations

    @PostMapping("/admissions/{admissionId}/consultations")
    @Operation(summary = "Request a specialist consultation for an inpatient (no OPD appointment)")
    @PreAuthorize("hasAuthority('treatment.order.create')")
    public ResponseEntity<ApiResponse<Consultation>> request(@PathVariable UUID admissionId, @RequestBody ConsultationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("CONSULTATION_REQUESTED", "Consultation requested.",
                consultations.request(admissionId, request)));
    }

    @GetMapping("/consultations")
    @Operation(summary = "Consultations: MINE (sent to me or my department), DEPARTMENT, SENT, ADMISSION")
    @PreAuthorize(READ)
    public ApiResponse<List<Consultation>> list(@RequestParam(defaultValue = "MINE") Box box, @RequestParam(required = false) UUID admissionId,
                                                @RequestParam(required = false) ReferralStatus status,
                                                @RequestParam(defaultValue = "false") boolean openOnly) {
        return ApiResponse.ok(consultations.list(box, admissionId, status, openOnly));
    }

    @GetMapping("/consultations/{id}")
    @PreAuthorize(READ)
    public ApiResponse<Consultation> get(@PathVariable UUID id) {
        return ApiResponse.ok(consultations.get(id));
    }

    @PostMapping("/consultations/{id}/assign")
    @PreAuthorize("hasAnyAuthority('treatment.order.create', 'treatment.referral.assign', 'treatment.encounter.override')")
    public ApiResponse<Consultation> assign(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        String doctor = body.get("doctorId");
        return ApiResponse.ok("CONSULTATION_ASSIGNED", "Consultation assigned.",
                consultations.assign(id, doctor == null || doctor.isBlank() ? null : UUID.fromString(doctor), body.get("note")));
    }

    @PostMapping("/consultations/{id}/accept")
    @PreAuthorize(DOCTOR)
    public ApiResponse<Consultation> accept(@PathVariable UUID id, @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok("CONSULTATION_ACCEPTED", "Consultation accepted.", consultations.accept(id, body == null ? null : body.get("note")));
    }

    @PostMapping("/consultations/{id}/decline")
    @PreAuthorize(DOCTOR)
    public ApiResponse<Consultation> decline(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("CONSULTATION_DECLINED", "Consultation declined.", consultations.decline(id, body.get("reason")));
    }

    @PostMapping("/consultations/{id}/defer")
    @PreAuthorize(DOCTOR)
    public ApiResponse<Consultation> defer(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("CONSULTATION_DEFERRED", "Consultation deferred.", consultations.defer(id, body.get("reason")));
    }

    @PostMapping("/consultations/{id}/start")
    @PreAuthorize(DOCTOR)
    public ApiResponse<Consultation> start(@PathVariable UUID id) {
        return ApiResponse.ok("CONSULTATION_STARTED", "Consultation started.", consultations.start(id));
    }

    @PostMapping("/consultations/{id}/complete")
    @PreAuthorize(DOCTOR)
    public ApiResponse<Consultation> complete(@PathVariable UUID id, @RequestBody CompleteRequest request) {
        return ApiResponse.ok("CONSULTATION_COMPLETED", "Consultation completed.", consultations.complete(id, request));
    }

    @PostMapping("/consultations/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('treatment.order.create', 'treatment.encounter.override')")
    public ApiResponse<Consultation> cancel(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("CONSULTATION_CANCELLED", "Consultation cancelled.", consultations.cancel(id, body.get("reason")));
    }

    // ------------------------------------------------------------------ investigations and acknowledgment

    @GetMapping("/admissions/{admissionId}/investigations")
    @PreAuthorize(READ)
    public ApiResponse<List<Investigation>> investigations(@PathVariable UUID admissionId, @RequestParam(required = false) String type,
                                                           @RequestParam(required = false) UUID orderedBy,
                                                           @RequestParam(defaultValue = "false") boolean awaitingMine,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
                                                           @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
                                                           @RequestParam(required = false) UUID roundSessionId) {
        return ApiResponse.ok(results.forAdmission(admissionId, type, orderedBy, awaitingMine, status, from, to, roundSessionId));
    }

    // ------------------------------------------------------------------ ward-round ordering

    /** The signed-in doctor's own open inpatient encounter on the admission (null when none yet) and whether they may order. */
    @GetMapping("/admissions/{admissionId}/my-encounter")
    @PreAuthorize("hasAuthority('treatment.read')")
    public ApiResponse<WardRoundOrdering.MyEncounter> myEncounter(@PathVariable UUID admissionId) {
        return ApiResponse.ok(wardRoundOrdering.find(admissionId));
    }

    /** Opens the doctor's own inpatient encounter on the admission when there is none (no OPD appointment involved). */
    @PostMapping("/admissions/{admissionId}/my-encounter")
    @PreAuthorize("hasAuthority('treatment.order.create')")
    public ApiResponse<WardRoundOrdering.MyEncounter> openMyEncounter(@PathVariable UUID admissionId) {
        return ApiResponse.ok("INPATIENT_ENCOUNTER_READY", "You can now order for this inpatient.", wardRoundOrdering.ensure(admissionId));
    }

    @PostMapping("/orders/{orderId}/acknowledge")
    @PreAuthorize("hasAuthority('treatment.result.acknowledge')")
    public ApiResponse<Investigation> acknowledge(@PathVariable UUID orderId, @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok("RESULT_ACKNOWLEDGED", "Result acknowledged.", results.acknowledge(orderId, body == null ? null : body.get("note")));
    }

    // ------------------------------------------------------------------ policy

    @GetMapping("/consultation-policy")
    @PreAuthorize("hasAnyAuthority('treatment.read', 'admission.careteam.manage')")
    public ApiResponse<Policy> policy() {
        return ApiResponse.ok(policies.current());
    }

    @PutMapping("/consultation-policy")
    @PreAuthorize("hasAnyAuthority('admission.careteam.manage', 'treatment.encounter.override')")
    public ApiResponse<Policy> updatePolicy(@RequestBody Policy request) {
        return ApiResponse.ok("CONSULTATION_POLICY_UPDATED", "Consultation policy saved.", policies.update(request));
    }
}

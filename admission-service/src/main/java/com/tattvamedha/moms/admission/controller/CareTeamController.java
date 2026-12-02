package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.admission.service.CareTeamService;
import com.tattvamedha.moms.admission.service.CareTeamService.Access;
import com.tattvamedha.moms.admission.service.CareTeamService.CareTeam;
import com.tattvamedha.moms.admission.service.CareTeamService.ConsultantRequest;
import com.tattvamedha.moms.admission.service.CareTeamService.CoveringRequest;
import com.tattvamedha.moms.admission.service.CareTeamService.Member;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Phase 25: care team of an admission (attending, consultants, covering, emergency access). */
@RestController
@RequestMapping("/api/v1/admissions")
@Tag(name = "IPD care team")
@RequiredArgsConstructor
public class CareTeamController {

    private static final String READ = "hasAnyAuthority('admission.read', 'treatment.read', 'internal.service')";
    private static final String DOCTOR = "hasAnyAuthority('treatment.encounter.manage', 'admission.careteam.manage')";

    private final CareTeamService careTeam;
    private final ScopeResolver scopes;

    @GetMapping("/admissions/{id}/care-team")
    @PreAuthorize(READ)
    public ApiResponse<CareTeam> get(@PathVariable UUID id) {
        return ApiResponse.ok(careTeam.careTeam(id));
    }

    @PostMapping("/admissions/{id}/care-team/covering")
    @Operation(summary = "Add a covering doctor for a stated period (attending doctor or care-team manager)")
    @PreAuthorize(DOCTOR)
    public ApiResponse<CareTeam> covering(@PathVariable UUID id, @RequestBody CoveringRequest request) {
        return ApiResponse.ok("CARE_TEAM_COVERING_ADDED", "Covering doctor added.", careTeam.addCovering(id, request));
    }

    @PostMapping("/admissions/{id}/care-team/emergency-access")
    @Operation(summary = "Emergency access with a reason (time-limited, audited)")
    @PreAuthorize("hasAuthority('admission.careteam.emergency')")
    public ApiResponse<CareTeam> emergency(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("CARE_TEAM_EMERGENCY_ACCESS", "Emergency access granted.", careTeam.emergencyAccess(id, body.get("reason")));
    }

    @PostMapping("/admissions/{id}/care-team/{memberId}/end")
    @PreAuthorize(DOCTOR)
    public ApiResponse<CareTeam> end(@PathVariable UUID id, @PathVariable UUID memberId, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("CARE_TEAM_MEMBER_ENDED", "Care team updated.", careTeam.endMember(id, memberId, body.get("reason")));
    }

    @GetMapping("/care-team/mine")
    @Operation(summary = "Admissions on whose care team the signed-in doctor is now")
    @PreAuthorize("hasAnyAuthority('admission.read', 'treatment.read')")
    public ApiResponse<List<UUID>> mine() {
        return ApiResponse.ok(careTeam.myAdmissions(scopes.hospitalScope()));
    }

    // ------------------------------------------------------------------ internal (treatment-service, records-service)

    @GetMapping("/internal/care-team/{admissionId}/access")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Access> access(@PathVariable UUID admissionId, @RequestParam(required = false) UUID staffId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(careTeam.access(scope.tenantId(), scope.hospitalId(), admissionId, staffId));
    }

    @GetMapping("/internal/care-team/{admissionId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<CareTeam> internalTeam(@PathVariable UUID admissionId) {
        return ApiResponse.ok(careTeam.careTeam(admissionId));
    }

    public record ConsultantBody(UUID referralId, UUID staffId, UUID departmentId, String departmentName, String reason) {
    }

    @PostMapping("/internal/care-team/{admissionId}/consultants")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Member> addConsultant(@PathVariable UUID admissionId, @RequestBody ConsultantBody b) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(careTeam.addConsultant(admissionId, new ConsultantRequest(scope.tenantId(), scope.hospitalId(),
                b.referralId(), b.staffId(), b.departmentId(), b.departmentName(), b.reason())));
    }

    public record ConsultantDoneBody(long followUpHours, String reason) {
    }

    @PostMapping("/internal/care-team/{admissionId}/consultants/{referralId}/done")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Boolean> consultantDone(@PathVariable UUID admissionId, @PathVariable UUID referralId,
                                               @RequestBody ConsultantDoneBody b) {
        Scope scope = scopes.hospitalScope();
        careTeam.consultantDone(scope.tenantId(), scope.hospitalId(), admissionId, referralId, b.followUpHours(), b.reason());
        return ApiResponse.ok(Boolean.TRUE);
    }
}

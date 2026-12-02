package com.tattvamedha.moms.treatment.client;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Phase 25: asks admission-service (owner of the care team) whether a doctor is on an admission's care team now, and
 * tells it when a consultant joins or finishes. Nothing is cached: expired access ends at the next action.
 */
@Component
public class CareTeamClient {

    private final InternalServiceClient client;

    public CareTeamClient(InternalServiceClient client) {
        this.client = client;
    }

    public Access access(Scope scope, UUID admissionId, UUID staffId) {
        String path = "/api/v1/admissions/internal/care-team/" + admissionId + "/access" + (staffId == null ? "" : "?staffId=" + staffId);
        return client.getOptional("admission-service", path, scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<Access>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("ADMISSION_NOT_FOUND", "Admission was not found at this hospital."));
    }

    public CareTeam careTeam(Scope scope, UUID admissionId) {
        return client.getOptional("admission-service", "/api/v1/admissions/internal/care-team/" + admissionId, scope.tenantId(),
                        scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<CareTeam>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("ADMISSION_NOT_FOUND", "Admission was not found at this hospital."));
    }

    public void addConsultant(Scope scope, UUID admissionId, UUID referralId, UUID staffId, UUID departmentId, String departmentName,
                              String reason) {
        try {
            client.post("admission-service", "/api/v1/admissions/internal/care-team/" + admissionId + "/consultants",
                    scope.tenantId(), scope.hospitalId(), "care-team-consultant:" + referralId,
                    Map.of("referralId", referralId, "staffId", staffId, "departmentId", departmentId,
                            "departmentName", departmentName == null ? "" : departmentName, "reason", reason == null ? "" : reason),
                    new ParameterizedTypeReference<ApiResponse<Object>>() { });
        } catch (RuntimeException e) {
            throw new ExternalServiceException("CARE_TEAM_UNAVAILABLE", "The care team could not be updated. Try again in a moment.");
        }
    }

    public void consultantDone(Scope scope, UUID admissionId, UUID referralId, long followUpHours, String reason) {
        try {
            client.post("admission-service", "/api/v1/admissions/internal/care-team/" + admissionId + "/consultants/" + referralId + "/done",
                    scope.tenantId(), scope.hospitalId(), "care-team-done:" + referralId + ":" + followUpHours,
                    Map.of("followUpHours", followUpHours, "reason", reason),
                    new ParameterizedTypeReference<ApiResponse<Object>>() { });
        } catch (RuntimeException e) {
            throw new ExternalServiceException("CARE_TEAM_UNAVAILABLE", "The care team could not be updated. Try again in a moment.");
        }
    }

    public record Access(UUID admissionId, UUID patientId, String admissionNumber, String admissionStatus, boolean admissionActive,
                         UUID attendingDoctorId, String attendingDoctorName, UUID departmentId, UUID wardId, String wardName,
                         String bedNumber, boolean member, List<String> roles) {

        /** Consultant-only membership (not attending, admitting, covering or emergency). */
        public boolean consultantOnly() {
            return member && roles.stream().allMatch("CONSULTANT"::equals);
        }
    }

    public record Member(UUID id, UUID staffId, String staffName, UUID departmentId, String departmentName, String role,
                         String sourceType, UUID sourceId, String reason, Instant startedAt, Instant expiresAt, Instant endedAt,
                         String endedByName, String endReason, String addedByName, boolean active) {
    }

    public record CareTeam(UUID admissionId, String admissionStatus, UUID attendingDoctorId, List<Member> active,
                           List<Member> history, boolean canManage, boolean amMember) {
    }
}

package com.tattvamedha.moms.treatment.client;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Asks admission-service (the owner of wards, admissions and the nursing roster) whether the signed-in staff member
 * covers a patient's current ward now, and which patients they cover. Nothing about coverage is cached here: every
 * nursing action is checked at the moment it is made.
 */
@Component
public class NursingAccessClient {

    public static final String SUPERVISE = "nursing.supervise";
    public static final String EXEMPT = "nursing.coverage.exempt";

    private final InternalServiceClient client;

    public NursingAccessClient(InternalServiceClient client) {
        this.client = client;
    }

    public AccessDecision access(Scope scope, UUID admissionId) {
        var a = scope.actor();
        String path = "/api/v1/admissions/internal/nursing/access?admissionId=" + admissionId
                + (a.staffId() == null ? "" : "&staffId=" + a.staffId())
                + "&supervise=" + a.has(SUPERVISE) + "&exempt=" + a.has(EXEMPT);
        return client.getOptional("admission-service", path, scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<AccessDecision>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("ADMISSION_NOT_FOUND", "Admission was not found at this hospital."));
    }

    /** Patients of the wards the signed-in staff member covers now (all wards for hospital-wide supervisors). */
    public List<WardPatient> coveredPatients(Scope scope, UUID wardId) {
        var a = scope.actor();
        if (a.staffId() == null) {
            return List.of();
        }
        String path = "/api/v1/admissions/internal/nursing/covered-patients?staffId=" + a.staffId() + "&supervise=" + a.has(SUPERVISE)
                + (wardId == null ? "" : "&wardId=" + wardId);
        return client.getOptional("admission-service", path, scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<List<WardPatient>>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ExternalServiceException("ROSTER_UNAVAILABLE", "The ward roster could not be read. Try again."));
    }

    public record AccessDecision(UUID admissionId, UUID patientId, UUID encounterId, UUID wardId, String wardName, String bedNumber,
                                 String admissionStatus, boolean active, boolean covered) {
    }

    public record WardPatient(UUID admissionId, String admissionNumber, UUID patientId, String patientName, String patientUhid,
                              UUID encounterId, UUID wardId, String wardName, String roomNumber, String bedNumber,
                              String status, String attendingDoctorName, Instant admittedAt, boolean wristbandActive) {
    }
}

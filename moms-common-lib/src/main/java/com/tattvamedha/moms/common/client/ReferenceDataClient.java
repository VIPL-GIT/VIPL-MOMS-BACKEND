package com.tattvamedha.moms.common.client;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;

/**
 * Typed synchronous lookups against the systems of record for shared references. Used for immediate validation
 * when a clinical or financial record is created, so that patient, clinician and service references are always
 * real and inside the caller's hospital.
 *
 * <p>Snapshot fields (names, UHID, prices) returned here are stored on the dependent record for display and
 * historical accuracy; the IDs remain the stable cross-service references.
 */
public class ReferenceDataClient {

    private final InternalServiceClient client;

    public ReferenceDataClient(InternalServiceClient client) {
        this.client = client;
    }

    /** The patient as registered at the scope's hospital. Fails if not registered there or not active. */
    public PatientRef activePatient(Scope scope, UUID patientId) {
        PatientRef p = client.getOptional("healthcare-consumer-service",
                        "/api/v1/healthcare-consumers/patients/" + patientId + "/summary",
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<PatientRef>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("PATIENT_NOT_FOUND",
                        "Patient record was not found at this hospital."));
        if (!"ACTIVE".equals(p.status())) {
            throw new BusinessRuleException("PATIENT_NOT_ACTIVE", "This patient record is " + p.status().toLowerCase() + ".");
        }
        return p;
    }

    /**
     * The appointment an encounter is opened from, at the scope's hospital. It must belong to {@code patientId} and
     * still be open (booked, checked in or in consultation).
     */
    public VisitRef appointmentForPatient(Scope scope, UUID appointmentId, UUID patientId) {
        java.util.Map<String, Object> a = client.getOptional("appointment-service", "/api/v1/appointments/appointments/" + appointmentId,
                        scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<java.util.Map<String, Object>>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("APPOINTMENT_NOT_FOUND", "Appointment was not found at this hospital."));
        VisitRef v = new VisitRef(appointmentId, uuid(a.get("patientId")), String.valueOf(a.get("status")));
        if (!patientId.equals(v.patientId())) {
            throw new BusinessRuleException("APPOINTMENT_PATIENT_MISMATCH", "This appointment does not belong to the selected patient.");
        }
        if (!java.util.Set.of("BOOKED", "CHECKED_IN", "IN_CONSULTATION").contains(v.status())) {
            throw new BusinessRuleException("APPOINTMENT_NOT_OPEN",
                    "This appointment is " + v.status().toLowerCase().replace('_', ' ') + "; a consultation cannot be started from it.");
        }
        return v;
    }

    /** The admission an inpatient record belongs to, at the scope's hospital: same patient, not discharged or cancelled. */
    public VisitRef admissionForPatient(Scope scope, UUID admissionId, UUID patientId) {
        java.util.Map<String, Object> detail = client.getOptional("admission-service", "/api/v1/admissions/admissions/" + admissionId,
                        scope.tenantId(), scope.hospitalId(),
                        new ParameterizedTypeReference<ApiResponse<java.util.Map<String, Object>>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("ADMISSION_NOT_FOUND", "Admission was not found at this hospital."));
        Object inner = detail.get("admission");
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> a = inner instanceof java.util.Map<?, ?> m ? (java.util.Map<String, Object>) m : detail;
        VisitRef v = new VisitRef(admissionId, uuid(a.get("patientId")), String.valueOf(a.get("status")));
        if (!patientId.equals(v.patientId())) {
            throw new BusinessRuleException("ADMISSION_PATIENT_MISMATCH", "This admission does not belong to the selected patient.");
        }
        if (!java.util.Set.of("ADMITTED", "DISCHARGE_INITIATED").contains(v.status())) {
            throw new BusinessRuleException("ADMISSION_NOT_ACTIVE", "This admission is " + v.status().toLowerCase().replace('_', ' ') + ".");
        }
        return v;
    }

    private static UUID uuid(Object o) {
        try {
            return o == null ? null : UUID.fromString(o.toString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** An active clinician assigned to the scope's hospital (and department when given). */
    public ClinicianRef clinician(Scope scope, UUID staffId, UUID departmentId, List<String> allowedStaffTypes) {
        ClinicianRef c = client.getOptional("administration-service",
                        "/api/v1/administration/internal/clinicians/" + staffId + "?tenantId=" + scope.tenantId()
                                + "&hospitalId=" + scope.hospitalId(),
                        null, null, new ParameterizedTypeReference<ClinicianRef>() { })
                .orElseThrow(() -> new ResourceNotFoundException("STAFF_NOT_FOUND", "Staff record was not found."));
        if (!c.active()) {
            throw new BusinessRuleException("STAFF_NOT_ACTIVE", c.displayName() + " is not currently active.");
        }
        if (!c.hospitalAssigned()) {
            throw new BusinessRuleException("DOCTOR_NOT_ASSIGNED_TO_HOSPITAL",
                    "The selected doctor is not assigned to this hospital.");
        }
        if (departmentId != null && !c.departmentIds().contains(departmentId)) {
            throw new BusinessRuleException("DOCTOR_NOT_IN_DEPARTMENT",
                    "The selected doctor is not assigned to this department.");
        }
        if (allowedStaffTypes != null && !allowedStaffTypes.contains(c.staffType())) {
            throw new BusinessRuleException("STAFF_TYPE_NOT_ALLOWED",
                    c.displayName() + " (" + c.staffType() + ") cannot be assigned to this activity.");
        }
        return c;
    }

    /**
     * Of the given staff ids, those that are active clinicians of an allowed type assigned to the scope's hospital
     * (and to the department when given). One request for the whole list.
     */
    public java.util.Set<UUID> eligibleClinicians(Scope scope, java.util.Collection<UUID> staffIds, UUID departmentId,
                                                  List<String> allowedStaffTypes) {
        if (staffIds == null || staffIds.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("tenantId", scope.tenantId());
        body.put("hospitalId", scope.hospitalId());
        body.put("departmentId", departmentId);
        body.put("staffIds", List.copyOf(staffIds));
        body.put("staffTypes", allowedStaffTypes == null ? List.of() : allowedStaffTypes);
        List<UUID> ids = client.post("administration-service", "/api/v1/administration/internal/clinicians/eligible",
                scope.tenantId(), scope.hospitalId(), null, body, new ParameterizedTypeReference<List<UUID>>() { });
        return ids == null ? java.util.Set.of() : java.util.Set.copyOf(ids);
    }

    /**
     * The department, which must exist, belong to the scope's hospital and be ACTIVE. Call this before storing a new
     * department reference (ward, schedule, encounter, charge, store, catalogue service...): permanent deletion only
     * waits out a quiet period after deactivation, so no new reference may be created once a department is inactive.
     * {@code null} is allowed and returns {@code null} (the field is optional on most records).
     */
    public DepartmentRef activeDepartment(Scope scope, UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        DepartmentRef d = client.getOptional("department-service", "/internal/departments/" + departmentId,
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<DepartmentRef>() { })
                .filter(found -> scope.hospitalId() == null || scope.hospitalId().equals(found.hospitalId()))
                .orElseThrow(() -> new ResourceNotFoundException("DEPARTMENT_NOT_FOUND",
                        "Department was not found at this hospital."));
        if (!"ACTIVE".equals(d.status())) {
            throw new BusinessRuleException("DEPARTMENT_NOT_ACTIVE",
                    d.name() + " is " + d.status().toLowerCase() + ". Choose an active department.");
        }
        return d;
    }

    /** Effective price of a catalog service for a tariff class on a date. */
    public PriceRef price(Scope scope, UUID serviceId, String tariffClass, LocalDate onDate) {
        String q = "?tariffClass=" + (tariffClass == null ? "GENERAL" : tariffClass)
                + (onDate == null ? "" : "&onDate=" + onDate);
        return client.getOptional("healthcare-service-catalog-service",
                        "/api/v1/healthcare-services/services/" + serviceId + "/price" + q,
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<PriceRef>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("SERVICE_NOT_FOUND", "Healthcare service was not found."));
    }

    public record PatientRef(UUID patientId, UUID tenantId, UUID hospitalId, String uhid, String mrn, String fullName,
                             String gender, LocalDate dateOfBirth, String bloodGroup, String mobile, String status) {
    }

    public record ClinicianRef(UUID staffId, UUID tenantId, String displayName, String staffType, String status,
                               boolean active, boolean hospitalAssigned, List<UUID> departmentIds) {
    }

    /** An appointment or admission as seen by a dependent record. */
    public record VisitRef(UUID id, UUID patientId, String status) {
    }

    public record DepartmentRef(UUID departmentId, UUID tenantId, UUID hospitalId, String code, String name, String status) {
    }

    public record PriceRef(UUID serviceId, String serviceCode, String serviceName, String serviceType, UUID departmentId,
                           String tariffClass, LocalDate priceDate, BigDecimal unitPrice, BigDecimal taxPercent,
                           String hsnSacCode, boolean discountAllowed, String priceSource) {
    }
}

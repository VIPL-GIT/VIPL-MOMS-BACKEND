package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.common.selfservice.SelfServiceQueries;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MOMS Patient app (read only). Limited to patients linked to the signed-in app account; only finished,
 * patient-appropriate data is returned (no internal notes, no unverified results).
 */
@RestController
public class PatientAppRecordsController {

    private final PatientSelfAccess access;
    private final JdbcTemplate jdbc;

    public PatientAppRecordsController(PatientSelfAccess access, JdbcTemplate jdbc) {
        this.access = access;
        this.jdbc = jdbc;
    }

    /** Prescriptions with their medicines (cancelled ones excluded). */
    @GetMapping("/api/v1/treatments/me/prescriptions")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> prescriptions(@RequestParam(required = false) UUID patientId,
                                                                        @RequestParam(defaultValue = "0") int page,
                                                                        @RequestParam(defaultValue = "20") int size) {
        PageResponse<Map<String, Object>> result = SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, prescription_number, prescriber_name, status, issued_at", "prescriptions",
                "status <> 'CANCELLED'", access.select(patientId), "issued_at DESC, id", page, size);
        for (Map<String, Object> p : result.content()) {
            p.put("items", jdbc.query("""
                    SELECT medicine_name, generic_name, strength, dosage_form, dose, route, frequency, duration_days, quantity, instructions
                    FROM prescription_items WHERE prescription_id = ? ORDER BY created_at, id""",
                    (rs, i) -> {
                        Map<String, Object> m = new java.util.LinkedHashMap<>();
                        m.put("medicineName", rs.getString(1));
                        m.put("genericName", rs.getString(2));
                        m.put("strength", rs.getString(3));
                        m.put("dosageForm", rs.getString(4));
                        m.put("dose", rs.getString(5));
                        m.put("route", rs.getString(6));
                        m.put("frequency", rs.getString(7));
                        m.put("durationDays", rs.getObject(8));
                        m.put("quantity", rs.getObject(9));
                        m.put("instructions", rs.getString(10));
                        return m;
                    }, p.get("id")));
        }
        return ApiResponse.ok(result);
    }

    /**
     * Visit history: date, doctor, department, type and the follow-up advice given to the patient. The diagnosis is shown
     * once the consultation is completed (as on the visit summary): provisional and final diagnoses, never differentials,
     * entries marked as made in error, or ones replaced by a correction. Clinical notes stay internal.
     */
    @GetMapping("/api/v1/treatments/me/visits")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> visits(@RequestParam(required = false) UUID patientId,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, encounter_number, encounter_type, status, doctor_name, department_name, started_at, "
                        + "completed_at, follow_up_date, follow_up_instructions, "
                        + "CASE WHEN status = 'COMPLETED' THEN (SELECT string_agg(d.description, '; ' ORDER BY d.primary_diagnosis DESC, d.created_at) "
                        + "FROM diagnoses d WHERE d.encounter_id = encounters.id AND d.status NOT IN ('ENTERED_IN_ERROR', 'SUPERSEDED') "
                        + "AND d.diagnosis_type <> 'DIFFERENTIAL') END AS diagnosis", "encounters", "status <> 'CANCELLED'",
                access.select(patientId), "started_at DESC, id", page, size));
    }

    /** Released procedure reports (for example ECG): verified by a clinician; drafts and internal notes are never shown. */
    @GetMapping("/api/v1/treatments/me/procedure-reports")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> procedureReports(@RequestParam(required = false) UUID patientId,
                                                                           @RequestParam(defaultValue = "0") int page,
                                                                           @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, order_number, service_name, performed_at, findings, interpretation, verified_at, "
                        + "verified_by_name, ordering_doctor_name", "procedure_studies", "status = 'VERIFIED'",
                access.select(patientId), "verified_at DESC, id", page, size));
    }
}

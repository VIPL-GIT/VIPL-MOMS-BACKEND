package com.tattvamedha.moms.admission.controller;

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

    /** Hospital stays: dates, doctor and the discharge advice given to the patient. */
    @GetMapping("/api/v1/admissions/me")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> admissions(@RequestParam(required = false) UUID patientId,
                                                                     @RequestParam(defaultValue = "0") int page,
                                                                     @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, admission_number, admission_type, status, attending_doctor_name, admitted_at, "
                        + "expected_discharge_date, discharged_at, follow_up_instructions, follow_up_date, "
                        // Phase 21: where the patient is now (only while admitted); no nursing notes or roster details.
                        + "CASE WHEN status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN (SELECT w.name FROM wards w WHERE w.id = admissions.ward_id) END AS ward_name, "
                        + "CASE WHEN status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN (SELECT b.room_number FROM ward_beds b WHERE b.id = admissions.current_bed_id) END AS room_number, "
                        + "CASE WHEN status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN (SELECT b.bed_number FROM ward_beds b WHERE b.id = admissions.current_bed_id) END AS bed_number, "
                        // Discharge diagnosis and summary are released to the patient only once the discharge is complete.
                        + "CASE WHEN status = 'DISCHARGED' THEN discharge_type END AS discharge_type, "
                        + "CASE WHEN status = 'DISCHARGED' THEN final_diagnosis END AS final_diagnosis, "
                        + "CASE WHEN status = 'DISCHARGED' THEN discharge_summary END AS discharge_summary", "admissions",
                "status <> 'CANCELLED'", access.select(patientId), "admitted_at DESC, id", page, size));
    }
}

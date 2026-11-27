package com.tattvamedha.moms.radiology.controller;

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

    /** Verified imaging reports (findings and impression as signed by the radiologist). */
    @GetMapping("/api/v1/radiology/me/reports")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> reports(@RequestParam(required = false) UUID patientId,
                                                                  @RequestParam(defaultValue = "0") int page,
                                                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, clinical_order_number, accession_number, service_name, ordering_doctor_name, "
                        + "performed_at, findings, impression, verified_at, verifier_name", "imaging_orders", "status = 'VERIFIED'",
                access.select(patientId), "verified_at DESC, id", page, size));
    }
}

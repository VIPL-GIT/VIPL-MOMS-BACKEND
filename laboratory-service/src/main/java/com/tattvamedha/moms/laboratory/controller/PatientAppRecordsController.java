package com.tattvamedha.moms.laboratory.controller;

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

    /** Verified laboratory reports only; results that are not verified are never shown to the patient. */
    @GetMapping("/api/v1/laboratory/me/reports")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> reports(@RequestParam(required = false) UUID patientId,
                                                                  @RequestParam(defaultValue = "0") int page,
                                                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, clinical_order_number, service_name, ordering_doctor_name, ordered_at, collected_at, "
                        + "verified_at, verifier_name", "lab_orders", "status = 'VERIFIED'",
                access.select(patientId), "verified_at DESC, id", page, size));
    }

    @GetMapping("/api/v1/laboratory/me/reports/{orderId}")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<Map<String, Object>> report(@PathVariable UUID orderId) {
        List<PatientSelfAccess.Link> links = access.links();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, hospital_id, tenant_id, patient_id, clinical_order_number, service_name, ordering_doctor_name,
                       collected_at, verified_at, verifier_name
                FROM lab_orders WHERE id = ? AND status = 'VERIFIED'""", orderId);
        Map<String, Object> o = rows.isEmpty() ? null : rows.get(0);
        if (o == null || links.stream().noneMatch(l -> l.patientId().equals(o.get("patient_id")) && l.tenantId().equals(o.get("tenant_id")))) {
            throw new ResourceNotFoundException("REPORT_NOT_FOUND", "Report not found.");
        }
        Map<String, Object> report = new java.util.LinkedHashMap<>();
        report.put("id", o.get("id"));
        report.put("hospitalId", o.get("hospital_id"));
        report.put("orderNumber", o.get("clinical_order_number"));
        report.put("testName", o.get("service_name"));
        report.put("orderedBy", o.get("ordering_doctor_name"));
        report.put("collectedAt", ts(o.get("collected_at")));
        report.put("verifiedAt", ts(o.get("verified_at")));
        report.put("verifiedBy", o.get("verifier_name"));
        report.put("results", jdbc.query("""
                SELECT parameter_name, numeric_value, text_value, unit, reference_range, flag
                FROM lab_results WHERE lab_order_id = ? ORDER BY sort_order, parameter_name""",
                (rs, i) -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("parameter", rs.getString(1));
                    m.put("value", rs.getBigDecimal(2) != null ? rs.getBigDecimal(2).stripTrailingZeros().toPlainString() : rs.getString(3));
                    m.put("unit", rs.getString(4));
                    m.put("referenceRange", rs.getString(5));
                    m.put("flag", rs.getString(6));
                    return m;
                }, orderId));
        return ApiResponse.ok(report);
    }

    private static Object ts(Object v) {
        return v instanceof java.sql.Timestamp t ? t.toInstant() : v;
    }
}

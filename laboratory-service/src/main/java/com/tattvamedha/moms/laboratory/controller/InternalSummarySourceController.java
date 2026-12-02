package com.tattvamedha.moms.laboratory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 23 (records-service only): laboratory orders of the given encounters for a visit or discharge summary.
 * Result values are returned only for VERIFIED orders; everything else is listed with its status so the summary can
 * show it as pending. Cancelled orders are left out.
 */
@RestController
@RequestMapping("/api/v1/laboratory/internal/summary-source")
public class InternalSummarySourceController {

    private final JdbcTemplate jdbc;
    private final ScopeResolver scopes;

    public InternalSummarySourceController(JdbcTemplate jdbc, ScopeResolver scopes) {
        this.jdbc = jdbc;
        this.scopes = scopes;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<List<Map<String, Object>>> orders(@RequestParam List<UUID> encounterIds) {
        Scope scope = scopes.hospitalScope();
        if (encounterIds.isEmpty()) {
            return ApiResponse.ok(List.of());
        }
        String in = String.join(",", java.util.Collections.nCopies(encounterIds.size(), "?"));
        List<Object> args = new ArrayList<>(List.of(scope.tenantId(), scope.hospitalId()));
        args.addAll(encounterIds);
        List<Map<String, Object>> orders = jdbc.query("""
                SELECT id, encounter_id, clinical_order_number, service_name, status, ordered_at, ordering_doctor_name,
                       verified_at, verifier_name, critical_result, specimen_number
                FROM lab_orders WHERE tenant_id = ? AND hospital_id = ? AND encounter_id IN (%s) AND status <> 'CANCELLED'
                ORDER BY ordered_at, id""".formatted(in), (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getObject("id"));
            m.put("encounterId", rs.getObject("encounter_id"));
            m.put("orderNumber", rs.getString("clinical_order_number"));
            m.put("testName", rs.getString("service_name"));
            m.put("status", rs.getString("status"));
            m.put("orderedAt", ts(rs.getTimestamp("ordered_at")));
            m.put("orderedBy", rs.getString("ordering_doctor_name"));
            m.put("verifiedAt", ts(rs.getTimestamp("verified_at")));
            m.put("verifiedBy", rs.getString("verifier_name"));
            m.put("critical", rs.getBoolean("critical_result"));
            m.put("specimenNumber", rs.getString("specimen_number"));
            return m;
        }, args.toArray());
        for (Map<String, Object> o : orders) {
            o.put("results", "VERIFIED".equals(o.get("status")) ? jdbc.query("""
                    SELECT parameter_name, unit, numeric_value, text_value, reference_range, flag, comment
                    FROM lab_results WHERE lab_order_id = ? ORDER BY sort_order, id""", (rs, i) -> {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("parameter", rs.getString(1));
                r.put("unit", rs.getString(2));
                java.math.BigDecimal n = rs.getBigDecimal(3);
                r.put("value", n != null ? n.stripTrailingZeros().toPlainString() : rs.getString(4));
                r.put("referenceRange", rs.getString(5));
                r.put("flag", rs.getString(6));
                r.put("comment", rs.getString(7));
                return r;
            }, o.get("id")) : List.of());
        }
        return ApiResponse.ok(orders);
    }

    private static String ts(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}

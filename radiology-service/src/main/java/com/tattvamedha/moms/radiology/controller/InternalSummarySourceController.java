package com.tattvamedha.moms.radiology.controller;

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
 * Phase 23 (records-service only): imaging orders of the given encounters for a visit or discharge summary. Findings
 * and impression are returned only once the report is VERIFIED; other orders are listed with their status.
 */
@RestController
@RequestMapping("/api/v1/radiology/internal/summary-source")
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
        return ApiResponse.ok(jdbc.query("""
                SELECT o.id, o.encounter_id, o.clinical_order_number, o.service_name, o.status, o.ordered_at, o.ordering_doctor_name,
                       o.performed_at, o.verified_at, o.verifier_name, o.reporter_name, o.findings, o.impression, o.accession_number,
                       e.modality, e.body_part
                FROM imaging_orders o LEFT JOIN imaging_examinations e ON e.id = o.examination_id
                WHERE o.tenant_id = ? AND o.hospital_id = ? AND o.encounter_id IN (%s) AND o.status <> 'CANCELLED'
                ORDER BY o.ordered_at, o.id""".formatted(in), (rs, i) -> {
            boolean verified = "VERIFIED".equals(rs.getString("status"));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getObject("id"));
            m.put("encounterId", rs.getObject("encounter_id"));
            m.put("orderNumber", rs.getString("clinical_order_number"));
            m.put("examination", rs.getString("service_name"));
            m.put("modality", rs.getString("modality"));
            m.put("bodyPart", rs.getString("body_part"));
            m.put("status", rs.getString("status"));
            m.put("orderedAt", ts(rs.getTimestamp("ordered_at")));
            m.put("orderedBy", rs.getString("ordering_doctor_name"));
            m.put("performedAt", ts(rs.getTimestamp("performed_at")));
            m.put("verifiedAt", ts(rs.getTimestamp("verified_at")));
            m.put("verifiedBy", rs.getString("verifier_name"));
            m.put("reportedBy", verified ? rs.getString("reporter_name") : null);
            m.put("findings", verified ? rs.getString("findings") : null);
            m.put("impression", verified ? rs.getString("impression") : null);
            m.put("accessionNumber", rs.getString("accession_number"));
            return m;
        }, args.toArray()));
    }

    private static String ts(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}

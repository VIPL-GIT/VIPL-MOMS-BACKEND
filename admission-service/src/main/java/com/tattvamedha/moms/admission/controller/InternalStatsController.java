package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operational statistics computed live from this service's own tables (consumed by reporting-service).
 * "Today" is the hospital calendar day in Asia/Kolkata.
 */
@RestController
@RequestMapping("/api/v1/admissions/internal/stats")
@RequiredArgsConstructor
public class InternalStatsController {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final ScopeResolver scopes;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('internal.service', 'reports.dashboard.read')")
    @Transactional(readOnly = true)
    public ApiResponse<Map<String, Object>> stats(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Scope scope = scopes.hospitalScope();
        LocalDate day = date == null ? LocalDate.now(ZONE) : date;
        Timestamp from = Timestamp.from(day.atStartOfDay(ZONE).toInstant());
        Timestamp to = Timestamp.from(day.plusDays(1).atStartOfDay(ZONE).toInstant());
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalBeds", jdbc.queryForObject("select count(*) from ward_beds where tenant_id=? and hospital_id=? and active", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("occupiedBeds", jdbc.queryForObject("select count(*) from bed_occupancies where tenant_id=? and hospital_id=? and released_at is null", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("bedsAwaitingHousekeeping", jdbc.queryForObject("select count(*) from ward_beds where tenant_id=? and hospital_id=? and active and housekeeping_status <> 'READY'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("activeAdmissions", jdbc.queryForObject("select count(*) from admissions where tenant_id=? and hospital_id=? and status in ('ADMITTED','DISCHARGE_INITIATED')", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("admissionsToday", jdbc.queryForObject("select count(*) from admissions where tenant_id=? and hospital_id=? and admitted_at >= ? and admitted_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("dischargesToday", jdbc.queryForObject("select count(*) from admissions where tenant_id=? and hospital_id=? and discharged_at >= ? and discharged_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("emergencyOpen", jdbc.queryForObject("select count(*) from emergency_visits where tenant_id=? and hospital_id=? and status in ('WAITING_TRIAGE','TRIAGED','UNDER_TREATMENT','OBSERVATION')", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        return ApiResponse.ok(stats);
    }
}

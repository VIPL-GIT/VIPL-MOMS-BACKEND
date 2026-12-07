package com.tattvamedha.moms.radiology.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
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
 * Imaging work counts computed live from this service's own tables (consumed by reporting-service for the role
 * dashboard). Counts only: no patient data. "Today" is the hospital calendar day in Asia/Kolkata, like the other
 * services' statistics.
 */
@RestController
@RequestMapping("/api/v1/radiology/internal/stats")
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
        stats.put("ordered", count("status = 'ORDERED'", scope));
        stats.put("scheduledToday", count("status = 'SCHEDULED' and scheduled_at >= ? and scheduled_at < ?", scope, from, to));
        stats.put("scheduled", count("status = 'SCHEDULED'", scope));
        stats.put("inProgress", count("status = 'IN_PROGRESS'", scope));
        stats.put("awaitingReport", count("status = 'PERFORMED'", scope));
        stats.put("awaitingVerification", count("status = 'REPORTED'", scope));
        stats.put("verifiedToday", count("verified_at >= ? and verified_at < ?", scope, from, to));
        return ApiResponse.ok(stats);
    }

    private BigDecimal count(String where, Scope scope, Object... more) {
        Object[] args = new Object[2 + more.length];
        args[0] = scope.tenantId();
        args[1] = scope.hospitalId();
        System.arraycopy(more, 0, args, 2, more.length);
        return jdbc.queryForObject("select count(*) from imaging_orders where tenant_id=? and hospital_id=? and " + where,
                BigDecimal.class, args);
    }
}

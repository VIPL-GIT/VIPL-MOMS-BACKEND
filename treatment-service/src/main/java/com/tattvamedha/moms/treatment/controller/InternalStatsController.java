package com.tattvamedha.moms.treatment.controller;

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
@RequestMapping("/api/v1/treatments/internal/stats")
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
        stats.put("openEncounters", jdbc.queryForObject("select count(*) from encounters where tenant_id=? and hospital_id=? and status = 'IN_PROGRESS'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("encountersCompletedToday", jdbc.queryForObject("select count(*) from encounters where tenant_id=? and hospital_id=? and completed_at >= ? and completed_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("prescriptionsToday", jdbc.queryForObject("select count(*) from prescriptions where tenant_id=? and hospital_id=? and issued_at >= ? and issued_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("surgeriesScheduledToday", jdbc.queryForObject("select count(*) from surgery_bookings where tenant_id=? and hospital_id=? and scheduled_start >= ? and scheduled_start < ? and status <> 'CANCELLED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        return ApiResponse.ok(stats);
    }
}

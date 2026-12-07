package com.tattvamedha.moms.appointment.controller;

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
@RequestMapping("/api/v1/appointments/internal/stats")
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
        stats.put("appointmentsToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status <> 'RESCHEDULED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("checkedInToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status in ('CHECKED_IN','IN_CONSULTATION')", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("completedToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status = 'COMPLETED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("noShowToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status = 'NO_SHOW'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("cancelledToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status = 'CANCELLED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("bookedToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status = 'BOOKED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        stats.put("pendingPaymentToday", jdbc.queryForObject("select count(*) from appointments where tenant_id=? and hospital_id=? and appointment_date = ? and status = 'PENDING_PAYMENT'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), java.sql.Date.valueOf(day)));
        return ApiResponse.ok(stats);
    }
}

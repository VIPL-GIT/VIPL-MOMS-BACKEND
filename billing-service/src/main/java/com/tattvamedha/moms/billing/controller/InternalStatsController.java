package com.tattvamedha.moms.billing.controller;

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
@RequestMapping("/api/v1/billing/internal/stats")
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
        stats.put("collectedToday", jdbc.queryForObject("select coalesce(sum(amount),0) from payments where tenant_id=? and hospital_id=? and status='COMPLETED' and payment_mode <> 'DEPOSIT' and received_at >= ? and received_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("outstandingAmount", jdbc.queryForObject("select coalesce(sum(balance_due),0) from invoices where tenant_id=? and hospital_id=? and status in ('ISSUED','PARTIALLY_PAID')", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("unbilledAmount", jdbc.queryForObject("select coalesce(sum(net_amount),0) from charges where tenant_id=? and hospital_id=? and status='UNBILLED'", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        stats.put("invoicesIssuedToday", jdbc.queryForObject("select count(*) from invoices where tenant_id=? and hospital_id=? and issued_at >= ? and issued_at < ?", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId(), from, to));
        stats.put("openClaims", jdbc.queryForObject("select count(*) from insurance_claims where tenant_id=? and hospital_id=? and status in ('SUBMITTED','QUERY_RAISED','APPROVED','PARTIALLY_APPROVED')", java.math.BigDecimal.class, scope.tenantId(), scope.hospitalId()));
        return ApiResponse.ok(stats);
    }
}

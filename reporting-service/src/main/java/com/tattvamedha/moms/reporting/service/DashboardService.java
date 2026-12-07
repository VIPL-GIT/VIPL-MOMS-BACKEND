package com.tattvamedha.moms.reporting.service;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Hospital dashboard (Flow N). Every figure comes from a live SQL aggregate in the service that owns the data.
 * Sections whose source is unreachable are returned as {@code available=false} - never as zeros.
 */
@Slf4j
@Service
public class DashboardService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final List<Source> SOURCES = List.of(
            new Source("patients", "healthcare-consumer-service", "/api/v1/healthcare-consumers/internal/stats"),
            new Source("opd", "appointment-service", "/api/v1/appointments/internal/stats"),
            new Source("clinical", "treatment-service", "/api/v1/treatments/internal/stats"),
            new Source("ipd", "admission-service", "/api/v1/admissions/internal/stats"),
            new Source("laboratory", "laboratory-service", "/api/v1/laboratory/internal/stats"),
            new Source("pharmacy", "pharmacy-service", "/api/v1/pharmacy/internal/stats"),
            new Source("finance", "billing-service", "/api/v1/billing/internal/stats"));

    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final ExecutorService pool = Executors.newFixedThreadPool(7);

    public DashboardService(InternalServiceClient client, ScopeResolver scopes) {
        this.client = client;
        this.scopes = scopes;
    }

    public record Section(String name, boolean available, Map<String, Object> metrics, String message) {
    }

    public record Dashboard(LocalDate date, Instant generatedAt, Map<String, Section> sections, Map<String, Object> derived) {
    }

    public Dashboard dashboard(LocalDate date) {
        Scope scope = scopes.hospitalScope();
        LocalDate day = date == null ? LocalDate.now(ZONE) : date;
        var security = SecurityContextHolder.getContext();
        var mdc = MDC.getCopyOfContextMap();
        Map<String, CompletableFuture<Section>> futures = new LinkedHashMap<>();
        // Revenue figures go only to people with a finance permission (6 Dec 2026): hiding them on screen is not
        // enough, so the section is not fetched or returned at all otherwise.
        boolean money = com.tattvamedha.moms.common.security.ActorResolver.current().hasAny("finance.read", "billing.report.read");
        for (Source s : SOURCES) {
            if ("finance".equals(s.name()) && !money) {
                continue;
            }
            futures.put(s.name(), CompletableFuture.supplyAsync(() -> {
                SecurityContextHolder.setContext(security);
                if (mdc != null) {
                    MDC.setContextMap(mdc);
                }
                try {
                    return fetch(scope, s, day);
                } finally {
                    SecurityContextHolder.clearContext();
                    MDC.clear();
                }
            }, pool));
        }
        Map<String, Section> sections = new LinkedHashMap<>();
        futures.forEach((k, f) -> sections.put(k, f.join()));
        return new Dashboard(day, Instant.now(), sections, derive(sections));
    }

    private Section fetch(Scope scope, Source s, LocalDate day) {
        try {
            return client.getOptional(s.service(), s.path() + "?date=" + day, scope.tenantId(), scope.hospitalId(),
                            new ParameterizedTypeReference<ApiResponse<Map<String, Object>>>() { })
                    .map(r -> new Section(s.name(), true, r.data(), null))
                    .orElseGet(() -> new Section(s.name(), false, Map.of(), "Statistics endpoint not found"));
        } catch (RuntimeException ex) {
            log.warn("Dashboard section unavailable section={} service={}", s.name(), s.service());
            return new Section(s.name(), false, Map.of(), "Source service unavailable");
        }
    }

    /** Ratios computed only when both inputs are present. */
    static Map<String, Object> derive(Map<String, Section> sections) {
        Map<String, Object> d = new LinkedHashMap<>();
        Section ipd = sections.get("ipd");
        if (ipd != null && ipd.available()) {
            BigDecimal total = number(ipd.metrics().get("totalBeds"));
            BigDecimal occupied = number(ipd.metrics().get("occupiedBeds"));
            if (total != null && occupied != null && total.signum() > 0) {
                d.put("bedOccupancyPercent", occupied.multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP));
            }
        }
        Section opd = sections.get("opd");
        if (opd != null && opd.available()) {
            BigDecimal booked = number(opd.metrics().get("appointmentsToday"));
            BigDecimal noShow = number(opd.metrics().get("noShowToday"));
            if (booked != null && noShow != null && booked.signum() > 0) {
                d.put("noShowRatePercent", noShow.multiply(BigDecimal.valueOf(100)).divide(booked, 1, RoundingMode.HALF_UP));
            }
        }
        return d;
    }

    private static BigDecimal number(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new BigDecimal(o.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private record Source(String name, String service, String path) {
    }
}

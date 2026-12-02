package com.tattvamedha.moms.common.history;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Base for a service's internal timeline endpoint. A subclass adds {@code @RestController} and
 * {@code @RequestMapping("/api/v1/<service>/internal/history")}; the endpoint is then
 * {@code GET .../internal/history/events}, callable only with a service token. The tenant comes from the
 * {@code X-Tenant-Id} header; hospitals and patients were authorised by the caller.
 */
public abstract class HistoryEventsEndpoint {

    private final HistoryQueryRunner runner;
    private final String union;
    private final ScopeResolver scopes;

    protected HistoryEventsEndpoint(HistoryQueryRunner runner, String union, ScopeResolver scopes) {
        this.runner = runner;
        this.union = union;
        this.scopes = scopes;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<HistoryPage> events(@RequestParam(required = false) List<UUID> patientId,
                                           @RequestParam List<UUID> hospitalId,
                                           @RequestParam(required = false) UUID actorId,
                                           @RequestParam(required = false) String cursor,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                           @RequestParam(required = false) String categories,
                                           @RequestParam(required = false) UUID encounterId,
                                           @RequestParam(defaultValue = "false") boolean patientAudience,
                                           @RequestParam(defaultValue = "20") int limit,
                                           @RequestParam(required = false) UUID admissionId) {
        return ApiResponse.ok(runner.run(union, HistorySources.query(scopes.tenantScope(), patientId, hospitalId, actorId,
                cursor, from, to, categories, encounterId, patientAudience, limit, admissionId)));
    }
}

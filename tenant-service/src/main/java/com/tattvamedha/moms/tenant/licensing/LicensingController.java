package com.tattvamedha.moms.tenant.licensing;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Licensing for the platform administrator: plans, subscriptions, licences, payments, requests, dashboard and reports.
 * Reading needs {@code licensing.read}; every change needs {@code licensing.manage}. Both are platform permissions
 * that organisation and hospital roles never hold.
 */
@RestController
@RequestMapping("/api/v1/licensing")
public class LicensingController {

    private final PlanService plans;
    private final SubscriptionService subscriptions;
    private final AllocationService allocations;
    private final LicensingQueries queries;

    public LicensingController(PlanService plans, SubscriptionService subscriptions, AllocationService allocations, LicensingQueries queries) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.allocations = allocations;
        this.queries = queries;
    }

    public record ReasonRequest(String reason) {
    }

    public record QuantityRequest(Integer licenses, String reason, String reference) {
    }

    public record FeaturesRequest(List<String> features, String reason) {
    }

    public record DecisionRequest(boolean approve, boolean apply, String note) {
    }

    // ---------------------------------------------------------------- catalogue and plans

    @GetMapping("/features")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<PlanService.Feature> features() {
        return plans.features();
    }

    @GetMapping("/plans")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<PlanService.Plan> plans(@RequestParam(defaultValue = "true") boolean includeInactive) {
        return plans.plans(includeInactive);
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public ResponseEntity<PlanService.Plan> createPlan(@RequestBody PlanService.PlanRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plans.create(r, LicensingActor.current()));
    }

    @PutMapping("/plans/{id}")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public PlanService.Plan updatePlan(@PathVariable UUID id, @RequestBody PlanService.PlanRequest r) {
        return plans.update(id, r, LicensingActor.current());
    }

    // ---------------------------------------------------------------- subscriptions

    @GetMapping("/subscriptions")
    @PreAuthorize("hasAuthority('licensing.read')")
    public LicensingQueries.Page<LicensingQueries.SubscriptionSummary> list(@RequestParam(required = false) String search,
                                                                            @RequestParam(required = false) String status,
                                                                            @RequestParam(required = false) UUID planId,
                                                                            @RequestParam(required = false) Integer expiringWithinDays,
                                                                            @RequestParam(required = false) String sort,
                                                                            @RequestParam(defaultValue = "0") int page,
                                                                            @RequestParam(defaultValue = "20") int size) {
        return queries.subscriptions(search, status, planId, expiringWithinDays, sort, page, size);
    }

    @PostMapping("/subscriptions")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public ResponseEntity<Map<String, Object>> create(@RequestBody SubscriptionService.CreateRequest r) {
        UUID id = subscriptions.create(r, LicensingActor.current());
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.detail(id));
    }

    @GetMapping("/subscriptions/{id}")
    @PreAuthorize("hasAuthority('licensing.read')")
    public Map<String, Object> detail(@PathVariable UUID id) {
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/licenses")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> licenses(@PathVariable UUID id, @RequestBody QuantityRequest r) {
        if (r.licenses() == null) throw LicensingErrors.invalid("VALIDATION_FAILED", "Enter the new number of hospital licences.");
        subscriptions.changeLicenses(id, r.licenses(), r.reason(), r.reference(), LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/renew")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> renew(@PathVariable UUID id, @RequestBody SubscriptionService.RenewRequest r) {
        subscriptions.renew(id, r, LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/suspend")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> suspend(@PathVariable UUID id, @RequestBody ReasonRequest r) {
        subscriptions.suspend(id, r.reason(), LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/reactivate")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> reactivate(@PathVariable UUID id, @RequestBody ReasonRequest r) {
        subscriptions.reactivate(id, r.reason(), LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/cancel")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> cancel(@PathVariable UUID id, @RequestBody ReasonRequest r) {
        subscriptions.cancel(id, r.reason(), LicensingActor.current());
        return queries.detail(id);
    }

    @PutMapping("/subscriptions/{id}/terms")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> terms(@PathVariable UUID id, @RequestBody SubscriptionService.TermsRequest r) {
        subscriptions.updateTerms(id, r, LicensingActor.current());
        return queries.detail(id);
    }

    @PutMapping("/subscriptions/{id}/features")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> features(@PathVariable UUID id, @RequestBody FeaturesRequest r) {
        subscriptions.setFeatures(id, r.features(), r.reason(), LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/subscriptions/{id}/payments")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> payment(@PathVariable UUID id, @RequestBody SubscriptionService.PaymentRequest r) {
        subscriptions.recordPayment(id, r, LicensingActor.current());
        return queries.detail(id);
    }

    @PostMapping("/allocations/{allocationId}/revoke")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, Object> revoke(@PathVariable UUID allocationId, @RequestBody ReasonRequest r) {
        allocations.revokeAllocation(allocationId, r.reason(), LicensingActor.current());
        return Map.of("revoked", true);
    }

    @GetMapping("/organisations/{tenantId}/history")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<Map<String, Object>> history(@PathVariable UUID tenantId) {
        return queries.transactions(tenantId, 500);
    }

    // ---------------------------------------------------------------- payments, requests, dashboard, reports

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<Map<String, Object>> payments(@RequestParam(required = false) UUID tenantId,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return queries.payments(tenantId, from, to);
    }

    @GetMapping("/requests")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<Map<String, Object>> requests(@RequestParam(required = false) String status, @RequestParam(required = false) UUID tenantId) {
        return queries.requests(tenantId, status);
    }

    @PostMapping("/requests/{requestId}/decision")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public List<Map<String, Object>> decide(@PathVariable UUID requestId, @RequestBody DecisionRequest r) {
        subscriptions.decide(requestId, r.approve(), r.apply(), r.note(), LicensingActor.current());
        return queries.requests(null, "PENDING");
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('licensing.read')")
    public Map<String, Object> dashboard(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return queries.dashboard(from, to);
    }

    @GetMapping("/reports/utilisation.csv")
    @PreAuthorize("hasAuthority('licensing.read')")
    public ResponseEntity<byte[]> utilisationCsv(@RequestParam(required = false) String status) {
        return csv("licence-utilisation.csv", queries.utilisationCsv(status));
    }

    @GetMapping("/reports/payments.csv")
    @PreAuthorize("hasAuthority('licensing.read')")
    public ResponseEntity<byte[]> paymentsCsv(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return csv("subscription-payments.csv", queries.paymentsCsv(from, to));
    }

    private static ResponseEntity<byte[]> csv(String name, String body) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(body.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- settings and migration

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('licensing.read')")
    public Map<String, String> settings() {
        return subscriptions.settings();
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public Map<String, String> updateSettings(@RequestBody Map<String, String> values) {
        return subscriptions.updateSettings(values, LicensingActor.current());
    }

    @GetMapping("/migration")
    @PreAuthorize("hasAuthority('licensing.read')")
    public List<Map<String, Object>> migration() {
        return allocations.migrationRuns();
    }

    @PostMapping("/migration/{tenantId}/rollback")
    @PreAuthorize("hasAuthority('licensing.manage')")
    public List<Map<String, Object>> rollback(@PathVariable UUID tenantId, @RequestBody ReasonRequest r) {
        allocations.rollbackLegacy(tenantId, r.reason(), LicensingActor.current());
        return allocations.migrationRuns();
    }
}

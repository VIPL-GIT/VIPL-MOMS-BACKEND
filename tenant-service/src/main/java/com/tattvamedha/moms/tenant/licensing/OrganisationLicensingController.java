package com.tattvamedha.moms.tenant.licensing;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's own organisation: its subscription and licences (read-only), requests for more licences, a
 * renewal or an upgrade, and the status line every staff member's portal shows. The organisation always comes from
 * the token, never from the request, so one organisation can never read or ask for another.
 */
@RestController
@RequestMapping("/api/v1/licensing/my-organisation")
public class OrganisationLicensingController {

    private final LicensingQueries queries;
    private final SubscriptionService subscriptions;
    private final PlanService plans;

    public OrganisationLicensingController(LicensingQueries queries, SubscriptionService subscriptions, PlanService plans) {
        this.queries = queries;
        this.subscriptions = subscriptions;
        this.plans = plans;
    }

    public record RequestBodyIn(String type, Integer licenses, UUID planId, String message) {
    }

    private static UUID organisation(LicensingActor actor) {
        if (actor.organizationId() == null) {
            throw LicensingErrors.forbidden("This page is for organisation users. Platform administrators use Licensing → Subscriptions.");
        }
        return actor.organizationId();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('tenant.subscription.read')")
    public Map<String, Object> summary() {
        return queries.organisation(organisation(LicensingActor.current()));
    }

    /** Status line for every signed-in staff member (no prices, no licence details). */
    @GetMapping("/status")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> status() {
        LicensingActor actor = LicensingActor.current();
        if (actor.organizationId() == null) return Map.of("subscribed", false);
        return queries.banner(actor.organizationId());
    }

    @GetMapping("/plans")
    @PreAuthorize("hasAuthority('tenant.license.request')")
    public List<Map<String, Object>> plans() {
        // Plans currently offered, to choose one in an upgrade request (the platform administrator agrees the terms).
        return plans.plans(false).stream().filter(p -> !"LEGACY".equals(p.planCode()))
                .map(p -> LicensingQueries.map("planId", p.id(), "planName", p.planName(), "description", p.description(),
                        "billingPeriod", p.billingPeriod(), "features", p.features()))
                .toList();
    }

    @PostMapping("/requests")
    @PreAuthorize("hasAuthority('tenant.license.request')")
    public ResponseEntity<Map<String, Object>> request(@RequestBody RequestBodyIn r) {
        LicensingActor actor = LicensingActor.current();
        UUID tenantId = organisation(actor);
        subscriptions.request(tenantId, r.type(), r.licenses(), r.planId(), r.message(), actor);
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.organisation(tenantId));
    }

    @PostMapping("/requests/{requestId}/cancel")
    @PreAuthorize("hasAuthority('tenant.license.request')")
    public Map<String, Object> cancel(@PathVariable UUID requestId) {
        LicensingActor actor = LicensingActor.current();
        UUID tenantId = organisation(actor);
        subscriptions.cancelRequest(tenantId, requestId, actor);
        return queries.organisation(tenantId);
    }
}

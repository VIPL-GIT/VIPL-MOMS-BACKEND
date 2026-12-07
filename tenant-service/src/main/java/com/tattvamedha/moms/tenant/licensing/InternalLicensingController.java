package com.tattvamedha.moms.tenant.licensing;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * For other services only (service tokens; the gateway refuses {@code /api/v1/internal/**}): hospital-service takes and
 * gives back hospital licences and runs the one-time legacy migration; every service reads entitlements.
 */
@RestController
public class InternalLicensingController {

    private final AllocationService allocations;
    private final LicensingQueries queries;

    public InternalLicensingController(AllocationService allocations, LicensingQueries queries) {
        this.allocations = allocations;
        this.queries = queries;
    }

    public record AllocateRequest(UUID tenantId, UUID hospitalId, String hospitalName, String idempotencyKey, UUID actorId, String actorName) {
    }

    public record ReleaseRequest(UUID tenantId, UUID hospitalId, String kind, String reason, UUID actorId, String actorName) {
    }

    public record LegacyRequest(UUID tenantId, List<AllocationService.LegacyHospital> hospitals) {
    }

    @PostMapping("/api/v1/internal/licensing/allocations")
    @PreAuthorize("hasAuthority('internal.service')")
    public AllocationService.Allocation allocate(@RequestBody AllocateRequest r) {
        return allocations.allocate(r.tenantId(), r.hospitalId(), r.hospitalName(), r.idempotencyKey(),
                LicensingActor.current().onBehalfOf(r.actorId(), r.actorName()));
    }

    @PostMapping("/api/v1/internal/licensing/allocations/release")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> release(@RequestBody ReleaseRequest r) {
        String kind = "COMPENSATED".equals(r.kind()) ? "COMPENSATED" : "RELEASED";
        boolean released = allocations.release(r.tenantId(), r.hospitalId(), kind, r.reason(),
                LicensingActor.current().onBehalfOf(r.actorId(), r.actorName()));
        return Map.of("released", released);
    }

    @GetMapping("/api/v1/internal/licensing/hospitals/{hospitalId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public AllocationService.Holding holding(@PathVariable UUID hospitalId, @RequestParam UUID tenantId) {
        return allocations.holding(tenantId, hospitalId);
    }

    @PostMapping("/api/v1/internal/licensing/legacy-migration")
    @PreAuthorize("hasAuthority('internal.service')")
    public AllocationService.LegacyResult legacy(@RequestBody LegacyRequest r) {
        return allocations.legacyMigrate(r.tenantId(), r.hospitals() == null ? List.of() : r.hospitals());
    }

    @GetMapping("/api/v1/internal/licensing/entitlements/{tenantId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> entitlements(@PathVariable UUID tenantId) {
        return queries.entitlements(tenantId);
    }
}

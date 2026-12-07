package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.common.entitlement.EntitlementService;
import com.tattvamedha.moms.common.entitlement.Entitlements;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** tenant-service owns the data: its own entitlement checks read the database directly instead of calling itself. */
@Component
@ConditionalOnProperty(prefix = "moms.entitlement", name = "enabled", havingValue = "true")
public class LocalEntitlementService extends EntitlementService {

    private final LicensingQueries queries;

    public LocalEntitlementService(LicensingQueries queries) {
        super(null, null, null, Duration.ZERO, Duration.ZERO, Duration.ZERO, Clock.systemUTC());
        this.queries = queries;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Entitlements get(UUID tenantId) {
        Map<String, Object> e = queries.entitlements(tenantId);
        return new Entitlements(tenantId, Boolean.TRUE.equals(e.get("subscribed")), (String) e.get("status"), (String) e.get("policy"),
                (LocalDate) e.get("endsOn"), (LocalDate) e.get("graceEndsOn"), new HashSet<>((List<String>) e.get("features")), true);
    }

    @Override
    public void evict(UUID tenantId) {
        // nothing cached
    }
}

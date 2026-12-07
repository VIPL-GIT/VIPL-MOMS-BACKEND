package com.tattvamedha.moms.common.entitlement;

import com.tattvamedha.moms.common.authz.AuthzRedis;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

/**
 * Organisation entitlements with a short cache. Source of truth: tenant-service
 * ({@code GET /api/v1/internal/licensing/entitlements/{tenantId}}). Redis holds a revision number per organisation
 * that tenant-service raises on every change, so a cached answer is dropped as soon as Redis shows a newer revision.
 *
 * <ul>
 *   <li>Redis available: cached answers are re-checked against the revision on every use (at most {@code maxAge}).</li>
 *   <li>Redis unavailable: a cached answer is used for {@code localTtl} only, then tenant-service is asked again.</li>
 *   <li>tenant-service unavailable: the last answer is used (up to {@code staleLimit}); with none, nothing is
 *       restricted ({@link Entitlements#unknown}) so patient care is never stopped by an outage.</li>
 * </ul>
 * Licence counts are never decided from this cache: tenant-service allocates licences under a database lock.
 */
public class EntitlementService {

    private static final Logger log = LoggerFactory.getLogger(EntitlementService.class);

    private record Cached(Entitlements value, String revision, Instant at) {
    }

    private final RestClient client;
    private final ServiceTokenIssuer tokens;
    private final AuthzRedis redis;
    private final Duration localTtl;
    private final Duration maxAge;
    private final Duration staleLimit;
    private final Clock clock;
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    public EntitlementService(RestClient client, ServiceTokenIssuer tokens, AuthzRedis redis, Duration localTtl, Duration maxAge,
                              Duration staleLimit, Clock clock) {
        this.client = client;
        this.tokens = tokens;
        this.redis = redis;
        this.localTtl = localTtl;
        this.maxAge = maxAge;
        this.staleLimit = staleLimit;
        this.clock = clock;
    }

    public Entitlements get(UUID tenantId) {
        Instant now = clock.instant();
        Cached c = cache.get(tenantId);
        Optional<String> revision = redis == null ? Optional.empty() : redis.getValue(EntitlementKeys.revision(tenantId));
        if (c != null) {
            boolean fresh = !c.value().known() || revision.isEmpty()
                    ? c.at().plus(localTtl).isAfter(now)
                    : revision.get().equals(c.revision()) && c.at().plus(maxAge).isAfter(now);
            if (fresh) return c.value();
        }
        try {
            Entitlements loaded = load(tenantId);
            if (cache.size() > 20_000) cache.clear();
            cache.put(tenantId, new Cached(loaded, revision.orElse(null), now));
            return loaded;
        } catch (RuntimeException e) {
            if (c != null && c.value().known() && c.at().plus(staleLimit).isAfter(now)) {
                log.warn("Entitlements unavailable, using last answer tenantId={} cause={}", tenantId, e.getClass().getSimpleName());
                return c.value();
            }
            log.warn("Entitlements unavailable and none cached, not restricting tenantId={} cause={}", tenantId, e.getClass().getSimpleName());
            Entitlements unknown = Entitlements.unknown(tenantId);
            // Remember the outage briefly (local TTL) so every request does not wait for tenant-service again.
            cache.put(tenantId, new Cached(unknown, revision.orElse(null), now));
            return unknown;
        }
    }

    /** Drops the cached answer (tenant-service calls this after its own changes). */
    public void evict(UUID tenantId) {
        cache.remove(tenantId);
    }

    @SuppressWarnings("unchecked")
    private Entitlements load(UUID tenantId) {
        Map<String, Object> body = client.get()
                .uri("http://tenant-service/api/v1/internal/licensing/entitlements/{tenantId}", tenantId)
                .headers(h -> h.setBearerAuth(tokens.token()))
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() { });
        if (body == null) return Entitlements.unknown(tenantId);
        Object f = body.get("features");
        return new Entitlements(tenantId, Boolean.TRUE.equals(body.get("subscribed")), (String) body.get("status"),
                (String) body.get("policy"), date(body.get("endsOn")), date(body.get("graceEndsOn")),
                f instanceof List<?> l ? new HashSet<>((List<String>) l) : new HashSet<>(), true);
    }

    private static LocalDate date(Object v) {
        return v == null ? null : LocalDate.parse(v.toString());
    }
}

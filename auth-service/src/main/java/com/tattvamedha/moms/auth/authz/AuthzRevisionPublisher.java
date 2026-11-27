package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.common.authz.AuthzRedis;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Pushes policy revisions from PostgreSQL to Redis so every service instance notices a permission change on its
 * next request. Changes are found by polling the (small, indexed) revision table, which also covers changes made
 * by other auth-service instances, SQL scripts and administration-service syncs.
 */
@Component
public class AuthzRevisionPublisher {

    private static final Logger log = LoggerFactory.getLogger(AuthzRevisionPublisher.class);
    private static final Duration OVERLAP = Duration.ofSeconds(5);

    private final PolicyStore store;
    private final AuthzRedis redis;
    private volatile Instant watermark = Instant.now().minus(Duration.ofDays(3650));

    public AuthzRevisionPublisher(PolicyStore store, ObjectProvider<AuthzRedis> redis) {
        this.store = store;
        this.redis = redis.getIfAvailable();
    }

    @Scheduled(fixedDelayString = "${moms.authz.publish-interval-ms:1000}", initialDelayString = "${moms.authz.publish-initial-delay-ms:2000}")
    public void publishChanges() {
        if (redis == null || !redis.available()) {
            return;
        }
        Instant started = Instant.now();
        try {
            Map<String, Long> changed = store.changedSince(watermark.minus(OVERLAP));
            if (!changed.isEmpty()) {
                redis.publishRevisions(changed);
                log.debug("Published {} authorization revisions", changed.size());
            }
            if (redis.available()) {
                watermark = started;
            }
        } catch (RuntimeException ex) {
            log.warn("Could not publish authorization revisions: {}", ex.getClass().getSimpleName());
        }
    }

    /** Called after a resolution: makes sure the revision keys it was computed from exist, and shares the set. */
    public void share(EffectiveAccess access) {
        if (redis == null || !redis.available()) {
            return;
        }
        String[] parts = access.stamp().split("\\.");
        redis.publishRevisions(AuthzRedis.revisions(Long.parseLong(parts[0].substring(1)), access.tenantId(),
                Long.parseLong(parts[1].substring(1)), access.userId(), Long.parseLong(parts[2].substring(1))));
        redis.putAccess(access);
    }
}

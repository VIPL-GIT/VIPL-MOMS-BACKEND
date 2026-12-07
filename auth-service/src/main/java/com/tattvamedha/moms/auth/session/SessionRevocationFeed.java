package com.tattvamedha.moms.auth.session;

import com.tattvamedha.moms.common.authz.AuthzRedis;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes signed-out sessions to Redis so the gateway can refuse them without calling auth-service on every
 * request (scale update, 6 Dec 2026).
 *
 * <p>Each sign-out is written after its transaction commits and kept longer than an access token can live. A
 * heartbeat marker says "sign-outs are being published"; if a write fails the marker is withdrawn, and gateways go
 * back to asking auth-service, so a Redis problem can never let a signed-out session through.</p>
 */
@Component
public class SessionRevocationFeed {

    private static final Logger log = LoggerFactory.getLogger(SessionRevocationFeed.class);

    private final ObjectProvider<AuthzRedis> redis;
    private final Duration keep;
    private final boolean enabled;

    public SessionRevocationFeed(ObjectProvider<AuthzRedis> redis,
                                 @Value("${moms.security.access-token-minutes:15}") long accessTokenMinutes,
                                 @Value("${moms.security.session-revocation-feed.enabled:true}") boolean enabled) {
        this.redis = redis;
        // Longer than any access token lives, so the gateway refuses the session until its tokens are dead.
        this.keep = Duration.ofMinutes(accessTokenMinutes + 5);
        this.enabled = enabled;
    }

    /** Call when a session is signed out or revoked; publishes after commit (or now, outside a transaction). */
    public void revoked(UUID sessionId) {
        AuthzRedis r = enabled ? redis.getIfAvailable() : null;
        if (r == null || sessionId == null) {
            return;
        }
        Runnable publish = () -> {
            if (!r.markSessionRevoked(sessionId.toString(), keep)) {
                r.stopRevocationFeed();
                log.warn("Sign-out could not be published; gateways will check sessions with auth-service sessionId={}", sessionId);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }

    /** Keeps the marker alive while Redis accepts writes (every instance may do this; it is idempotent). */
    @Scheduled(fixedDelayString = "${moms.security.session-revocation-feed.heartbeat:PT60S}", initialDelayString = "PT5S")
    public void heartbeat() {
        AuthzRedis r = enabled ? redis.getIfAvailable() : null;
        if (r != null) {
            r.heartbeatRevocationFeed(Duration.ofMinutes(3));
        }
    }
}

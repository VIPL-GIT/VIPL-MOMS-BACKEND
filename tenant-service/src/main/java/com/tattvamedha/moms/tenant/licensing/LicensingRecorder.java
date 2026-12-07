package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.common.authz.AuthzRedis;
import com.tattvamedha.moms.common.entitlement.EntitlementKeys;
import com.tattvamedha.moms.common.entitlement.EntitlementService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Writes the licensing history (transactions, status changes, the organisation's audit log) in the caller's
 * transaction, and after commit tells every service that the organisation's entitlements changed (Redis revision).
 */
@Component
public class LicensingRecorder {

    private static final Logger log = LoggerFactory.getLogger(LicensingRecorder.class);

    private final JdbcTemplate jdbc;
    private final ObjectProvider<AuthzRedis> redis;
    private final ObjectProvider<EntitlementService> entitlements;

    public LicensingRecorder(JdbcTemplate jdbc, ObjectProvider<AuthzRedis> redis, ObjectProvider<EntitlementService> entitlements) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.entitlements = entitlements;
    }

    public void transaction(UUID tenantId, UUID subscriptionId, String type, Integer before, Integer after, UUID hospitalId,
                            String reference, String note, LicensingActor actor) {
        jdbc.update("""
                INSERT INTO license_transactions (id, tenant_id, subscription_id, transaction_type, quantity_before, quantity_after,
                    hospital_id, reference, note, actor_id, actor_name, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())""",
                UUID.randomUUID(), tenantId, subscriptionId, type, before, after, hospitalId, trim(reference, 120), trim(note, 1000),
                actor.userId(), trim(actor.name(), 200));
        if (actor.userId() != null) {
            jdbc.update("""
                    INSERT INTO tenant_audit_logs (id, tenant_id, actor_id, action, entity_type, entity_id, description, created_at, updated_at, version)
                    VALUES (?, ?, ?, ?, 'Licensing', ?, ?, now(), now(), 0)""",
                    UUID.randomUUID(), tenantId, actor.userId(), "LICENSING_" + type, subscriptionId, trim(note, 1000));
        }
        log.info("Licensing {} tenantId={} subscriptionId={} hospitalId={} before={} after={}", type, tenantId, subscriptionId, hospitalId,
                before, after);
    }

    public void status(UUID tenantId, String entityType, UUID entityId, String from, String to, String reason, LicensingActor actor) {
        if (to.equals(from)) return;
        jdbc.update("""
                INSERT INTO license_status_history (id, tenant_id, entity_type, entity_id, from_status, to_status, reason, actor_id, actor_name, changed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), tenantId, entityType, entityId, from, to, trim(reason, 500), actor.userId(), trim(actor.name(), 200),
                Timestamp.from(Instant.now()));
    }

    /** After commit: raise the organisation's entitlement revision so cached answers everywhere are dropped. */
    public void changed(UUID tenantId) {
        Runnable publish = () -> {
            EntitlementService local = entitlements.getIfAvailable();
            if (local != null) local.evict(tenantId);
            AuthzRedis r = redis.getIfAvailable();
            if (r != null && r.increment(EntitlementKeys.revision(tenantId)).isEmpty()) {
                log.warn("Entitlement revision not published (Redis unavailable); other services refresh within their local TTL tenantId={}", tenantId);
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

    static String trim(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}

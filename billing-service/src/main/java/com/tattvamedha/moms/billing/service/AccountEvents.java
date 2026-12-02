package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.common.security.ActorResolver;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Append-only financial history of a billing account (the database refuses updates and deletes). */
@Component
@RequiredArgsConstructor
public class AccountEvents {

    private final JdbcTemplate jdbc;

    public void record(UUID tenantId, UUID hospitalId, UUID accountId, String type, String detail, BigDecimal amount,
                       String referenceType, UUID referenceId) {
        if (accountId == null) {
            return;
        }
        UUID actor = ActorResolver.currentUserIdOrNull();
        String name = actor == null ? "System" : ActorResolver.currentDisplayName();
        jdbc.update("""
                INSERT INTO billing_account_events (id, tenant_id, hospital_id, account_id, event_type, detail, amount,
                                                    reference_type, reference_id, actor_id, actor_name, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), tenantId, hospitalId, accountId, type, truncate(detail, 1000), amount, referenceType, referenceId,
                actor, truncate(name, 200), Timestamp.from(Instant.now()));
    }

    public List<Map<String, Object>> list(UUID accountId, int limit) {
        return jdbc.queryForList("""
                SELECT event_type AS "eventType", detail, amount, reference_type AS "referenceType", reference_id AS "referenceId",
                       actor_name AS "actorName", occurred_at AS "occurredAt"
                FROM billing_account_events WHERE account_id = ? ORDER BY occurred_at DESC, id DESC LIMIT ?""", accountId, limit);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}

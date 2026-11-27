package com.tattvamedha.moms.common.outbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Transactional outbox. Called inside the business transaction, so the event is persisted if and only if the
 * business change commits. {@link OutboxRelay} delivers it asynchronously with retry, backoff and dead-lettering.
 *
 * <p>The idempotency key is forwarded as the {@code Idempotency-Key} header; consumers (billing, audit,
 * notification) de-duplicate on it, so redelivery after a timeout cannot create duplicate charges or alerts.
 */
public class OutboxService {

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public OutboxService(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID enqueue(OutboxMessage message) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO outbox_events (id, event_type, aggregate_type, aggregate_id, destination_service,
                    destination_path, tenant_id, hospital_id, idempotency_key, payload, status, attempts,
                    next_attempt_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), 'PENDING', 0, ?, ?)
                ON CONFLICT (idempotency_key) DO NOTHING
                """,
                id, message.eventType(), message.aggregateType(), message.aggregateId(), message.destinationService(),
                message.destinationPath(), message.tenantId(), message.hospitalId(), message.idempotencyKey(),
                json.writeValueAsString(message.payload()), java.sql.Timestamp.from(Instant.now()),
                java.sql.Timestamp.from(Instant.now()));
        return id;
    }

    /** One event to be delivered by POST to {@code http://destinationService + destinationPath}. */
    public record OutboxMessage(
            String eventType,
            String aggregateType,
            UUID aggregateId,
            String destinationService,
            String destinationPath,
            UUID tenantId,
            UUID hospitalId,
            String idempotencyKey,
            Object payload) {
    }
}

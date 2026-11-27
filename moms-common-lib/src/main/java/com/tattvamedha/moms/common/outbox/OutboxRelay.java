package com.tattvamedha.moms.common.outbox;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Delivers outbox events. Rows are claimed with {@code FOR UPDATE SKIP LOCKED} and a short lease, so several
 * replicas can relay concurrently without double-sending and the HTTP call is made outside any row lock.
 *
 * <p>Retry: exponential backoff (5s, 10s, 20s ... capped at 15 min). After {@code maxAttempts} the event moves to
 * DEAD (dead-letter) and is logged at ERROR for operator action; it can be re-queued by setting status=PENDING.
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcTemplate jdbc;
    private final InternalServiceClient client;
    private final int maxAttempts;
    private final int batchSize;

    public OutboxRelay(JdbcTemplate jdbc, InternalServiceClient client, int maxAttempts, int batchSize) {
        this.jdbc = jdbc;
        this.client = client;
        this.maxAttempts = maxAttempts;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${moms.platform.outbox.poll-interval-ms:3000}",
            initialDelayString = "${moms.platform.outbox.initial-delay-ms:10000}")
    public void relay() {
        List<Claimed> batch = claim();
        for (Claimed event : batch) {
            deliver(event);
        }
    }

    List<Claimed> claim() {
        Instant now = Instant.now();
        return jdbc.query("""
                UPDATE outbox_events SET status = 'IN_FLIGHT', next_attempt_at = ?
                WHERE id IN (
                    SELECT id FROM outbox_events
                    WHERE (status = 'PENDING' OR status = 'IN_FLIGHT') AND next_attempt_at <= ?
                    ORDER BY created_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED)
                RETURNING id, destination_service, destination_path, tenant_id, hospital_id, idempotency_key,
                          CAST(payload AS text) AS payload_text, attempts, event_type
                """,
                (rs, i) -> new Claimed(
                        rs.getObject("id", UUID.class),
                        rs.getString("destination_service"),
                        rs.getString("destination_path"),
                        rs.getObject("tenant_id", UUID.class),
                        rs.getObject("hospital_id", UUID.class),
                        rs.getString("idempotency_key"),
                        rs.getString("payload_text"),
                        rs.getInt("attempts"),
                        rs.getString("event_type")),
                Timestamp.from(now.plus(Duration.ofMinutes(2))), Timestamp.from(now), batchSize);
    }

    void deliver(Claimed event) {
        try {
            client.postJson(event.service(), event.path(), event.tenantId(), event.hospitalId(),
                    event.idempotencyKey(), event.payload());
            jdbc.update("UPDATE outbox_events SET status='PUBLISHED', published_at=?, attempts=attempts+1, last_error=NULL WHERE id=?",
                    Timestamp.from(Instant.now()), event.id());
            log.debug("Outbox event delivered type={} id={} destination={}", event.eventType(), event.id(), event.service());
        } catch (RuntimeException ex) {
            int attempts = event.attempts() + 1;
            String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (attempts >= maxAttempts) {
                jdbc.update("UPDATE outbox_events SET status='DEAD', attempts=?, last_error=? WHERE id=?",
                        attempts, truncate(error), event.id());
                log.error("Outbox event dead-lettered type={} id={} destination={} attempts={}",
                        event.eventType(), event.id(), event.service(), attempts);
            } else {
                long delaySeconds = Math.min(900, 5L * (1L << Math.min(attempts - 1, 10)));
                jdbc.update("UPDATE outbox_events SET status='PENDING', attempts=?, last_error=?, next_attempt_at=? WHERE id=?",
                        attempts, truncate(error), Timestamp.from(Instant.now().plusSeconds(delaySeconds)), event.id());
                log.warn("Outbox delivery failed type={} id={} destination={} attempt={} retryInSeconds={}",
                        event.eventType(), event.id(), event.service(), attempts, delaySeconds);
            }
        }
    }

    private static String truncate(String s) {
        return s.length() > 990 ? s.substring(0, 990) : s;
    }

    record Claimed(UUID id, String service, String path, UUID tenantId, UUID hospitalId, String idempotencyKey,
                   String payload, int attempts, String eventType) {
    }
}

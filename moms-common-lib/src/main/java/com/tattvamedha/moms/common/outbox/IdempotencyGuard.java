package com.tattvamedha.moms.common.outbox;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer-side de-duplication. {@link #firstTime(String, String)} records the key inside the consumer's
 * transaction and returns false on a redelivery, making event consumers idempotent.
 *
 * <p>Requires the {@code processed_messages} table (platform migration).
 */
public class IdempotencyGuard {

    private final JdbcTemplate jdbc;

    public IdempotencyGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstTime(String idempotencyKey, String consumer) {
        int inserted = jdbc.update("""
                INSERT INTO processed_messages (idempotency_key, consumer, processed_at)
                VALUES (?, ?, ?) ON CONFLICT (idempotency_key, consumer) DO NOTHING
                """, idempotencyKey, consumer, Timestamp.from(Instant.now()));
        return inserted == 1;
    }
}

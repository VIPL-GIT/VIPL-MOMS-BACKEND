package com.tattvamedha.moms.medicine;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.common.persistence.PlatformRetentionJob;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Outbox / idempotency retention on a real database: only old PUBLISHED rows and old keys go. */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PlatformRetentionIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.platform.retention.batch", () -> "100");
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformRetentionJob retention;

    private String event(String status, int ageDays, boolean published) {
        String key = "ret-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO outbox_events (id, event_type, aggregate_type, destination_service, destination_path, idempotency_key,
                    payload, status, next_attempt_at, created_at, published_at)
                VALUES (?, 'X', 'X', 'audit-service', '/x', ?, '{}'::jsonb, ?, now(), now() - (? * interval '1 day'),
                        CASE WHEN ? THEN now() - (? * interval '1 day') END)""",
                UUID.randomUUID(), key, status, ageDays, published, ageDays);
        return key;
    }

    private boolean exists(String key) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE idempotency_key = ?", Long.class, key) == 1;
    }

    @Test
    void onlyOldPublishedEventsAndOldIdempotencyKeysArePurged() {
        String oldPublished = event("PUBLISHED", 20, true);
        String recentPublished = event("PUBLISHED", 2, true);
        String oldPending = event("PENDING", 20, false);
        String oldDead = event("DEAD", 60, false);
        // A backlog larger than one batch is drained in batches within one run.
        jdbc.update("""
                INSERT INTO outbox_events (id, event_type, aggregate_type, destination_service, destination_path, idempotency_key,
                    payload, status, next_attempt_at, created_at, published_at)
                SELECT gen_random_uuid(), 'X', 'X', 'audit-service', '/x', 'bulk-' || g || '-' || gen_random_uuid(), '{}'::jsonb,
                       'PUBLISHED', now(), now() - interval '30 days', now() - interval '30 days' FROM generate_series(1, 450) g""");
        jdbc.update("INSERT INTO processed_messages (idempotency_key, consumer, processed_at) VALUES ('old-key', 'c', now() - interval '45 days'), ('new-key', 'c', now())");

        long purged = retention.purge(Instant.now());

        assertThat(purged).isGreaterThanOrEqualTo(452);
        assertThat(exists(oldPublished)).isFalse();
        assertThat(exists(recentPublished)).isTrue();
        assertThat(exists(oldPending)).isTrue();
        assertThat(exists(oldDead)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE idempotency_key LIKE 'bulk-%'", Long.class)).isZero();
        assertThat(jdbc.queryForList("SELECT idempotency_key FROM processed_messages WHERE idempotency_key IN ('old-key','new-key')", String.class))
                .containsExactly("new-key");
    }
}

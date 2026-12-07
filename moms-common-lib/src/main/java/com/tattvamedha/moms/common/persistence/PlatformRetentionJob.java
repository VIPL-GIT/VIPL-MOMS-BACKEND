package com.tattvamedha.moms.common.persistence;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Keeps the platform bookkeeping tables bounded. Every business write also writes an outbox event, so at millions
 * of transactions these tables would otherwise grow forever and slow the relay and the idempotency checks.
 *
 * <ul>
 *   <li>{@code outbox_events}: PUBLISHED rows older than {@code outboxDays} (default 14). PENDING, IN_FLIGHT and
 *       DEAD are never touched: DEAD needs an operator.</li>
 *   <li>{@code processed_messages}: idempotency keys older than {@code processedDays} (default 30), far beyond the
 *       relay's retry span (back-off capped at 15 minutes).</li>
 *   <li>{@code deletion_tombstones}: reconciled rows older than 180 days; late-reference rows are kept.</li>
 * </ul>
 * Deletes run in batches of {@code batch} rows, each its own short statement, at most {@code maxBatches} per run, so
 * a backlog is worked off over several runs without long locks. Safe on several instances.
 */
public class PlatformRetentionJob {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(PlatformRetentionJob.class);

    private final JdbcTemplate jdbc;
    private final Duration outboxAge;
    private final Duration processedAge;
    private final int batch;
    private final int maxBatches;

    public PlatformRetentionJob(JdbcTemplate jdbc, int outboxDays, int processedDays, int batch, int maxBatches) {
        this.jdbc = jdbc;
        this.outboxAge = Duration.ofDays(Math.max(1, outboxDays));
        this.processedAge = Duration.ofDays(Math.max(1, processedDays));
        this.batch = Math.max(100, batch);
        this.maxBatches = Math.max(1, maxBatches);
    }


    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.platform.retention.cron:0 17 * * * *}")
    public void runOnSchedule() {
        if (jobLock == null) {
            run();
            return;
        }
        jobLock.runExclusive("platform.retention", java.time.Duration.ofMinutes(50), java.time.Duration.ofMinutes(5), () -> run());
    }

    public void run() {
        purge(Instant.now());
    }

    /** Returns the number of rows deleted. */
    public long purge(Instant now) {
        long outbox = drain("""
                DELETE FROM outbox_events WHERE id IN (SELECT id FROM outbox_events
                WHERE status = 'PUBLISHED' AND published_at < ? LIMIT ?)""", Timestamp.from(now.minus(outboxAge)));
        long processed = drain("""
                DELETE FROM processed_messages WHERE (idempotency_key, consumer) IN (SELECT idempotency_key, consumer
                FROM processed_messages WHERE processed_at < ? LIMIT ?)""", Timestamp.from(now.minus(processedAge)));
        long tombstones = drain("""
                DELETE FROM deletion_tombstones WHERE id IN (SELECT id FROM deletion_tombstones
                WHERE reconciled_at < ? AND late_references IS NULL LIMIT ?)""", Timestamp.from(now.minus(Duration.ofDays(180))));
        if (outbox + processed + tombstones > 0) {
            log.info("Retention purged outboxPublished={} processedMessages={} tombstones={}", outbox, processed, tombstones);
        }
        return outbox + processed + tombstones;
    }

    private long drain(String sql, Timestamp cutoff) {
        long total = 0;
        for (int i = 0; i < maxBatches; i++) {
            int n = jdbc.update(sql, cutoff, batch);
            total += n;
            if (n < batch) {
                break;
            }
        }
        return total;
    }
}

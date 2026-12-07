package com.tattvamedha.moms.common.scheduling;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Makes a scheduled job run on one instance at a time when a service runs on several instances (scale update,
 * 6 Dec 2026). Without it, every instance runs every {@code @Scheduled} job: daily alerts are sent twice, expiry and
 * charge runs repeat, and the database does the same work N times.
 *
 * <p>The lock is one row per job in {@code moms_job_locks}, taken with a single {@code INSERT ... ON CONFLICT ...
 * WHERE locked_until <= now()} statement and given back with an {@code UPDATE}. Nothing depends on the database
 * session, so it works through a transaction-pooling connection pooler (PgBouncer), where advisory locks do not.
 * A crashed instance's lock expires after {@code lockAtMost}. {@code lockAtLeast} keeps the lock after a quick run,
 * so an instance whose clock is a little behind does not run a cron job a second time.
 *
 * <p>If the lock table cannot be reached the job is skipped on this pass (and logged); it runs at the next pass.
 *
 * <p>Usage: the {@code @Scheduled} method calls {@link #runExclusive}; the job body stays a normal method that tests
 * can call directly. The lock statements run in their own short transactions, never inside the job's transaction.
 */
public class ClusterJobLock {

    private static final Logger log = LoggerFactory.getLogger(ClusterJobLock.class);

    private final Supplier<JdbcTemplate> jdbcSource;
    private final Supplier<TransactionOperations> txSource;
    private final String owner;
    private final AtomicBoolean tableReady = new AtomicBoolean();

    public ClusterJobLock(JdbcTemplate jdbc) {
        this(() -> jdbc, () -> null, defaultOwner());
    }

    /** Suppliers are read when a job first runs, so bean order at start-up does not matter. */
    public ClusterJobLock(Supplier<JdbcTemplate> jdbc, Supplier<TransactionOperations> tx, String owner) {
        this.jdbcSource = jdbc;
        this.txSource = tx;
        this.owner = owner.length() > 120 ? owner.substring(0, 120) : owner;
    }

    public static String defaultOwner() {
        return ManagementFactory.getRuntimeMXBean().getName() + "/" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Same as {@link #runExclusive} but the job runs in one database transaction (as {@code @Transactional} would). */
    public boolean runExclusiveInTransaction(String name, Duration lockAtMost, Duration lockAtLeast, Runnable job) {
        TransactionOperations tx = txSource.get();
        return runExclusive(name, lockAtMost, lockAtLeast,
                tx == null ? job : () -> tx.executeWithoutResult(status -> job.run()));
    }

    /**
     * Runs {@code job} if no other instance holds {@code name}. Returns true if it ran here.
     *
     * @param lockAtMost  the longest the job can take; after this another instance may run it (crash safety)
     * @param lockAtLeast the shortest the lock is held, even when the job finishes sooner
     */
    public boolean runExclusive(String name, Duration lockAtMost, Duration lockAtLeast, Runnable job) {
        if (jdbcSource.get() == null) {
            job.run(); // no database in this service: nothing to coordinate with
            return true;
        }
        if (!tryLock(name, lockAtMost)) {
            log.debug("Job {} is running on another instance; skipped here", name);
            return false;
        }
        try {
            job.run();
            return true;
        } finally {
            unlock(name, lockAtLeast);
        }
    }

    boolean tryLock(String name, Duration lockAtMost) {
        try {
            ensureTable();
            int rows = jdbcSource.get().update("""
                    INSERT INTO moms_job_locks (name, locked_until, locked_at, locked_by)
                    VALUES (?, now() + make_interval(secs => ?), now(), ?)
                    ON CONFLICT (name) DO UPDATE SET locked_until = EXCLUDED.locked_until,
                        locked_at = EXCLUDED.locked_at, locked_by = EXCLUDED.locked_by
                    WHERE moms_job_locks.locked_until <= now()""", name, (double) lockAtMost.toSeconds(), owner);
            return rows == 1;
        } catch (RuntimeException ex) {
            log.warn("Job lock {} unavailable, skipping this pass: {}", name, ex.getClass().getSimpleName());
            return false;
        }
    }

    void unlock(String name, Duration lockAtLeast) {
        try {
            jdbcSource.get().update("""
                    UPDATE moms_job_locks SET locked_until = GREATEST(now(), locked_at + make_interval(secs => ?))
                    WHERE name = ? AND locked_by = ?""", (double) lockAtLeast.toSeconds(), name, owner);
        } catch (RuntimeException ex) {
            log.warn("Job lock {} not released (expires on its own): {}", name, ex.getClass().getSimpleName());
        }
    }

    /** The table also comes from the platform migrations; this covers services that do not run them. */
    private void ensureTable() {
        if (tableReady.get()) {
            return;
        }
        jdbcSource.get().execute("""
                CREATE TABLE IF NOT EXISTS moms_job_locks (
                    name VARCHAR(120) PRIMARY KEY,
                    locked_until TIMESTAMPTZ NOT NULL,
                    locked_at TIMESTAMPTZ NOT NULL,
                    locked_by VARCHAR(160) NOT NULL)""");
        tableReady.set(true);
    }
}

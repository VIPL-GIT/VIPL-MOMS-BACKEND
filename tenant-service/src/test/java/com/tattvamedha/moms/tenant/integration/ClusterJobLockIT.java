package com.tattvamedha.moms.tenant.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.common.scheduling.ClusterJobLock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Scheduled jobs run on one instance at a time (scale update, 6 Dec 2026). Two "instances" share one database. */
@EnabledIfEnvironmentVariable(named = "TENANT_IT_DB_URL", matches = ".+")
@SpringBootTest
class ClusterJobLockIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("TENANT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @Autowired ClusterJobLock lock;
    @Autowired JdbcTemplate jdbc;

    @Test
    void aSecondInstanceSkipsTheJobWhileTheFirstHoldsItAndRunsAfterItExpires() {
        String job = "test." + UUID.randomUUID();
        ClusterJobLock other = new ClusterJobLock(() -> jdbc, () -> null, "other-instance");
        AtomicInteger runs = new AtomicInteger();

        boolean outer = lock.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, () -> {
            runs.incrementAndGet();
            // While this instance runs the job, the other instance must not.
            assertThat(other.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, runs::incrementAndGet)).isFalse();
        });
        assertThat(outer).isTrue();
        assertThat(runs).hasValue(1);

        // Released (lockAtLeast zero): the other instance may run it now.
        assertThat(other.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, runs::incrementAndGet)).isTrue();
        assertThat(runs).hasValue(2);
    }

    @Test
    void lockAtLeastStopsAnImmediateSecondRunAndACrashedHolderExpires() {
        String job = "test." + UUID.randomUUID();
        ClusterJobLock other = new ClusterJobLock(() -> jdbc, () -> null, "other-instance");
        AtomicInteger runs = new AtomicInteger();
        assertThat(lock.runExclusive(job, Duration.ofMinutes(5), Duration.ofMinutes(5), runs::incrementAndGet)).isTrue();
        assertThat(other.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, runs::incrementAndGet)).isFalse();

        // Simulate a holder that crashed long ago: its lock time is over, so the job runs again.
        jdbc.update("UPDATE moms_job_locks SET locked_until = now() - interval '1 second' WHERE name = ?", job);
        assertThat(other.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, runs::incrementAndGet)).isTrue();
        assertThat(runs).hasValue(2);
    }

    @Test
    void aFailingJobStillReleasesTheLock() {
        String job = "test." + UUID.randomUUID();
        try {
            lock.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, () -> { throw new IllegalStateException("boom"); });
        } catch (IllegalStateException expected) {
            // the job's own failure reaches the caller
        }
        assertThat(lock.runExclusive(job, Duration.ofMinutes(5), Duration.ZERO, () -> { })).isTrue();
    }
}

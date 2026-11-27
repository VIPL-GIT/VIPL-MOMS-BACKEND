package com.tattvamedha.moms.common.authz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Cache hit / miss, revision-based invalidation through a real Redis server, Redis outages, auth-service outages
 * and time-limited assignments. Redis tests run when a {@code redis-server} binary is available.
 */
class EffectiveAccessCacheTest {

    static Process redisProcess;
    static int redisPort;

    @BeforeAll
    static void startRedis() throws Exception {
        String binary = List.of("/usr/bin/redis-server", "/usr/local/bin/redis-server").stream()
                .filter(p -> new File(p).canExecute()).findFirst().orElse(null);
        if (binary == null) {
            return;
        }
        try (ServerSocket s = new ServerSocket(0)) {
            redisPort = s.getLocalPort();
        }
        redisProcess = new ProcessBuilder(binary, "--port", String.valueOf(redisPort), "--save", "", "--appendonly", "no")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        Thread.sleep(400);
    }

    @AfterAll
    static void stopRedis() {
        if (redisProcess != null) {
            redisProcess.destroy();
        }
    }

    /** A stand-in for auth-service: the policy and its revisions live here. */
    static class FakeAuth implements EffectiveAccessLoader {
        final Map<UUID, Set<String>> permissions = new ConcurrentHashMap<>();
        final AtomicInteger calls = new AtomicInteger();
        final AtomicReference<Long> userRevision = new AtomicReference<>(1L);
        volatile boolean down;
        volatile Instant expiresAt;
        AuthzRedis redis;

        @Override
        public EffectiveAccess load(UUID userId, UUID hospitalId) {
            calls.incrementAndGet();
            if (down) {
                throw new IllegalStateException("auth-service unreachable");
            }
            String stamp = AuthzKeys.stamp(1, 0, userRevision.get());
            EffectiveAccess a = new EffectiveAccess(userId, TENANT, hospitalId, hospitalId, true, stamp,
                    permissions.getOrDefault(userId, Set.of()), Set.of("NURSE"), List.of(), expiresAt, true);
            if (redis != null) {
                redis.publishRevisions(AuthzRedis.revisions(1, TENANT, 0, userId, userRevision.get()));
                redis.putAccess(a);
            }
            return a;
        }

        void revoke(UUID user, Set<String> remaining) {
            permissions.put(user, remaining);
            long next = userRevision.updateAndGet(v -> v + 1);
            if (redis != null) {
                redis.publishRevisions(Map.of(AuthzKeys.user(user), next));
            }
        }
    }

    static final UUID TENANT = UUID.randomUUID();
    final UUID user = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();

    @Test
    void withoutRedisASetIsReusedForTheLocalTtlOnly() throws Exception {
        FakeAuth auth = new FakeAuth();
        auth.permissions.put(user, Set.of("treatment.vitals.record"));
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofMillis(300), Duration.ofSeconds(60),
                Duration.ofMinutes(5), 1000);
        assertThat(cache.get(user, hospital).has("treatment.vitals.record")).isTrue();
        cache.get(user, hospital);
        assertThat(auth.calls.get()).isEqualTo(1);
        auth.revoke(user, Set.of());
        Thread.sleep(350);
        assertThat(cache.get(user, hospital).has("treatment.vitals.record")).isFalse();
        assertThat(auth.calls.get()).isEqualTo(2);
        assertThat(cache.stats().l1Hits()).isEqualTo(1);
    }

    @Test
    void differentHospitalsNeverShareASet() {
        FakeAuth auth = new FakeAuth();
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofMinutes(1), Duration.ofMinutes(1),
                Duration.ofMinutes(5), 1000);
        UUID other = UUID.randomUUID();
        assertThat(cache.get(user, hospital).hospitalId()).isEqualTo(hospital);
        assertThat(cache.get(user, other).hospitalId()).isEqualTo(other);
        assertThat(auth.calls.get()).isEqualTo(2);
    }

    @Test
    void revocationThroughRedisIsSeenOnTheNextRequest() {
        Assumptions.assumeTrue(redisProcess != null, "redis-server not installed");
        try (AuthzRedis redis = redis(Duration.ofSeconds(30))) {
            FakeAuth auth = new FakeAuth();
            auth.redis = redis;
            auth.permissions.put(user, Set.of("billing.refund.approve"));
            EffectiveAccessCache cache = new EffectiveAccessCache(auth, redis, Duration.ofSeconds(10),
                    Duration.ofSeconds(60), Duration.ofMinutes(5), 1000);
            assertThat(cache.get(user, hospital).has("billing.refund.approve")).isTrue();
            for (int i = 0; i < 50; i++) {
                cache.get(user, hospital);
            }
            assertThat(auth.calls.get()).isEqualTo(1);   // 50 hits, one revision MGET each
            auth.revoke(user, Set.of());
            assertThat(cache.get(user, hospital).has("billing.refund.approve")).isFalse();
            assertThat(auth.calls.get()).isEqualTo(2);

            // A second instance picks the new set from the shared cache without calling auth-service.
            EffectiveAccessCache other = new EffectiveAccessCache(auth, redis, Duration.ofSeconds(10),
                    Duration.ofSeconds(60), Duration.ofMinutes(5), 1000);
            other.get(user, hospital);          // first sight: nothing in L1, loads once
            auth.revoke(user, Set.of("billing.read"));
            cache.get(user, hospital);          // instance 1 reloads (revision changed)
            int before = auth.calls.get();
            assertThat(other.get(user, hospital).has("billing.read")).isTrue();
            assertThat(auth.calls.get()).isEqualTo(before);     // served from Redis (L2)
            assertThat(other.stats().l2Hits()).isEqualTo(1);
        }
    }

    @Test
    void revisionKeysOnlyMoveForward() {
        Assumptions.assumeTrue(redisProcess != null, "redis-server not installed");
        try (AuthzRedis redis = redis(Duration.ofSeconds(30))) {
            UUID u = UUID.randomUUID();
            redis.publishRevisions(AuthzRedis.revisions(5, TENANT, 3, u, 9));
            redis.publishRevisions(AuthzRedis.revisions(4, TENANT, 2, u, 8));   // late writer with older values
            assertThat(redis.stamp(u, TENANT)).contains("g5.t3.u9");
        }
    }

    @Test
    void redisOutageFallsBackToAuthServiceAndTheShortTtl() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        try (AuthzRedis redis = new AuthzRedis("127.0.0.1", closedPort, null, 0, Duration.ofMillis(150),
                Duration.ofMinutes(5), Duration.ofSeconds(30))) {
            FakeAuth auth = new FakeAuth();
            auth.permissions.put(user, Set.of("laboratory.read"));
            EffectiveAccessCache cache = new EffectiveAccessCache(auth, redis, Duration.ofMillis(200),
                    Duration.ofSeconds(60), Duration.ofMinutes(5), 1000);
            // The first lookup goes to auth-service; the second checks Redis and pays for one failed connection
            // attempt. How long that takes depends on the machine (client start-up, and Windows retries a refused
            // localhost connection for about 2 s), so it is bounded loosely. What matters is that later lookups do
            // not wait for Redis again during the cool-down.
            long start = System.nanoTime();
            assertThat(cache.get(user, hospital).has("laboratory.read")).isTrue();
            assertThat(cache.get(user, hospital).has("laboratory.read")).isTrue();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            assertThat(redis.available()).isFalse();             // cool-down after the first failure
            long later = System.nanoTime();
            assertThat(cache.get(user, hospital).has("laboratory.read")).isTrue();
            assertThat(cache.get(user, hospital).has("laboratory.read")).isTrue();
            assertThat(Duration.ofNanos(System.nanoTime() - later)).isLessThan(Duration.ofMillis(500));
            auth.revoke(user, Set.of());
            Thread.sleep(250);
            assertThat(cache.get(user, hospital).has("laboratory.read")).isFalse();
        }
    }

    @Test
    void authServiceOutageUsesARecentSetThenFailsClosed() throws Exception {
        FakeAuth auth = new FakeAuth();
        auth.permissions.put(user, Set.of("pharmacy.read"));
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofMillis(50), Duration.ofSeconds(60),
                Duration.ofMillis(400), 1000);
        cache.get(user, hospital);
        auth.down = true;
        Thread.sleep(100);
        assertThat(cache.get(user, hospital).has("pharmacy.read")).isTrue();    // stale, within the fallback window
        assertThat(cache.stats().staleServed()).isEqualTo(1);
        Thread.sleep(400);
        assertThatThrownBy(() -> cache.get(user, hospital)).isInstanceOf(AuthzUnavailableException.class);
        assertThatThrownBy(() -> cache.get(UUID.randomUUID(), hospital)).isInstanceOf(AuthzUnavailableException.class);
    }

    @Test
    void setsExpireWhenATimeLimitedAssignmentChanges() throws Exception {
        FakeAuth auth = new FakeAuth();
        auth.expiresAt = Instant.now().plusMillis(150);
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofMinutes(5), Duration.ofMinutes(5),
                Duration.ofMinutes(5), 1000);
        cache.get(user, hospital);
        cache.get(user, hospital);
        assertThat(auth.calls.get()).isEqualTo(1);
        Thread.sleep(200);
        auth.expiresAt = null;
        cache.get(user, hospital);
        assertThat(auth.calls.get()).isEqualTo(2);
    }

    @Test
    void concurrentChecksAndChangesStayConsistent() throws Exception {
        Assumptions.assumeTrue(redisProcess != null, "redis-server not installed");
        try (AuthzRedis redis = redis(Duration.ofSeconds(30))) {
            FakeAuth auth = new FakeAuth();
            auth.redis = redis;
            auth.permissions.put(user, Set.of("x.read"));
            EffectiveAccessCache cache = new EffectiveAccessCache(auth, redis, Duration.ofSeconds(10),
                    Duration.ofSeconds(60), Duration.ofMinutes(5), 1000);
            ExecutorService pool = Executors.newFixedThreadPool(8);
            AtomicInteger checks = new AtomicInteger();
            long start = System.nanoTime();
            for (int t = 0; t < 8; t++) {
                pool.submit(() -> {
                    for (int i = 0; i < 2000; i++) {
                        cache.get(user, hospital);
                        checks.incrementAndGet();
                    }
                });
            }
            for (int i = 0; i < 20; i++) {
                auth.revoke(user, i % 2 == 0 ? Set.of() : Set.of("x.read"));
                Thread.sleep(5);
            }
            auth.revoke(user, Set.of());
            pool.shutdown();
            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
            double perCheckUs = (System.nanoTime() - start) / 1000.0 / checks.get();
            System.out.printf("EffectiveAccessCache: %d checks with Redis revision MGET, %.1f us per check (8 threads), "
                    + "%d loads%n", checks.get(), perCheckUs, auth.calls.get());
            // After the last change every reader sees the final state.
            assertThat(cache.get(user, hospital).has("x.read")).isFalse();
        }
    }

    @Test
    void wireFormatRoundTrips() {
        EffectiveAccess a = new EffectiveAccess(user, TENANT, hospital, null, true, "g1.t2.u3",
                Set.of("a.b", "c.d"), Set.of("NURSE"), List.of(hospital), Instant.ofEpochMilli(123456), true);
        EffectiveAccess b = AuthzRedis.decode(AuthzRedis.encode(a));
        assertThat(b).isEqualTo(a);
    }

    static final AtomicInteger DATABASE = new AtomicInteger();

    /** Each test gets its own Redis database, so revision keys (which only move forward) never leak between tests. */
    private static AuthzRedis redis(Duration coolDown) {
        return new AuthzRedis("127.0.0.1", redisPort, null, DATABASE.incrementAndGet() % 16, Duration.ofMillis(500),
                Duration.ofMinutes(5), coolDown);
    }
}

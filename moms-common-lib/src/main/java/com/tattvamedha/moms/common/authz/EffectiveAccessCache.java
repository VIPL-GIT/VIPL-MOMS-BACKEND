package com.tattvamedha.moms.common.authz;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Two-level cache of effective permission sets.
 *
 * <ul>
 *   <li>L1: in-process hash map keyed by user + requested hospital. An entry is used only while its policy stamp
 *       still matches the revision keys in Redis (one MGET per request), or - without Redis - for a short local
 *       TTL. Entries also expire when a time-limited role assignment starts or ends.</li>
 *   <li>L2: Redis entry per user + hospital + stamp, written by auth-service, shared by all instances.</li>
 *   <li>Miss: one call to auth-service, which resolves from PostgreSQL.</li>
 * </ul>
 * A revoked permission therefore stops working on the next request once auth-service publishes the new revision
 * (normally within about a second), and within {@code localTtl} when Redis is unavailable. It never depends on the
 * access-token lifetime.
 */
public class EffectiveAccessCache {

    private static final Logger log = LoggerFactory.getLogger(EffectiveAccessCache.class);

    private record Key(UUID userId, UUID requestedHospitalId) {
    }

    private record Entry(EffectiveAccess access, long loadedAtNanos) {
    }

    private final EffectiveAccessLoader loader;
    private final AuthzRedis redis;
    private final Duration localTtl;
    private final Duration maxAge;
    private final Duration staleFallback;
    private final int maxEntries;
    private final Map<Key, Entry> l1 = new ConcurrentHashMap<>();
    /** A set loaded from auth-service this recently counts as verified even without Redis. */
    static final long VERIFIED_WINDOW_NANOS = Duration.ofSeconds(2).toNanos();

    private final LongAdder l1Hits = new LongAdder();
    private final LongAdder l2Hits = new LongAdder();
    private final LongAdder loads = new LongAdder();
    private final LongAdder staleServed = new LongAdder();

    public EffectiveAccessCache(EffectiveAccessLoader loader, AuthzRedis redis, Duration localTtl, Duration maxAge,
                                Duration staleFallback, int maxEntries) {
        this.loader = Objects.requireNonNull(loader);
        this.redis = redis;
        this.localTtl = localTtl;
        this.maxAge = maxAge;
        this.staleFallback = staleFallback;
        this.maxEntries = maxEntries;
    }

    /**
     * A resolved set and whether it was confirmed current during this call: loaded from auth-service, or matched
     * against the live revision keys in Redis. Unverified sets come from the short local TTL (Redis unavailable)
     * or the stale fallback (auth-service unavailable); high-risk actions must not rely on them.
     */
    public record Lookup(EffectiveAccess access, boolean verified, boolean stale) {
    }

    public EffectiveAccess get(UUID userId, UUID requestedHospitalId) {
        return lookup(userId, requestedHospitalId).access();
    }

    /** Forces a fresh answer from auth-service (used before high-risk actions when the cached set is unverified). */
    public EffectiveAccess refresh(UUID userId, UUID requestedHospitalId) {
        EffectiveAccess loaded = loader.load(userId, requestedHospitalId);
        loads.increment();
        store(new Key(userId, requestedHospitalId), loaded, System.nanoTime());
        return loaded;
    }

    public Lookup lookup(UUID userId, UUID requestedHospitalId) {
        Key key = new Key(userId, requestedHospitalId);
        long now = System.nanoTime();
        Entry entry = l1.get(key);
        String currentStamp = null;
        if (entry != null && !expired(entry.access())) {
            long age = now - entry.loadedAtNanos();
            if (redis != null && redis.available()) {
                Optional<String> stamp = redis.stamp(userId, entry.access().tenantId());
                if (stamp.isPresent()) {
                    currentStamp = stamp.get();
                    if (currentStamp.equals(entry.access().stamp()) && age < maxAge.toNanos()) {
                        l1Hits.increment();
                        return new Lookup(entry.access(), true, false);
                    }
                } else if (age < localTtl.toNanos()) {
                    l1Hits.increment();
                    return new Lookup(entry.access(), age < VERIFIED_WINDOW_NANOS, false);
                }
            } else if (age < localTtl.toNanos()) {
                l1Hits.increment();
                return new Lookup(entry.access(), age < VERIFIED_WINDOW_NANOS, false);
            }
        }
        if (currentStamp != null) {
            Optional<EffectiveAccess> shared = redis.getAccess(userId, requestedHospitalId, currentStamp);
            if (shared.isPresent() && !expired(shared.get())) {
                l2Hits.increment();
                store(key, shared.get(), now);
                return new Lookup(shared.get(), true, false);
            }
        }
        try {
            EffectiveAccess loaded = loader.load(userId, requestedHospitalId);
            loads.increment();
            store(key, loaded, now);
            return new Lookup(loaded, true, false);
        } catch (RuntimeException ex) {
            if (entry != null && now - entry.loadedAtNanos() < staleFallback.toNanos()) {
                staleServed.increment();
                log.warn("Permission service unavailable; using permissions resolved {}s ago for userId={} "
                        + "(high-risk actions refused)", Duration.ofNanos(now - entry.loadedAtNanos()).toSeconds(), userId);
                return new Lookup(entry.access(), false, true);
            }
            throw new AuthzUnavailableException("Access checks are temporarily unavailable. Please try again shortly.", ex);
        }
    }

    private void store(Key key, EffectiveAccess access, long now) {
        if (l1.size() >= maxEntries) {
            l1.clear();
        }
        l1.put(key, new Entry(access, now));
    }

    private static boolean expired(EffectiveAccess access) {
        return access.expiresAt() != null && !Instant.now().isBefore(access.expiresAt());
    }

    /** Drops every cached set of a user (used by auth-service right after it changes that user). */
    public void evictUser(UUID userId) {
        l1.keySet().removeIf(k -> k.userId().equals(userId));
    }

    public void evictAll() {
        l1.clear();
    }

    public Stats stats() {
        return new Stats(l1Hits.sum(), l2Hits.sum(), loads.sum(), staleServed.sum(), l1.size());
    }

    public record Stats(long l1Hits, long l2Hits, long loads, long staleServed, int entries) {
    }
}

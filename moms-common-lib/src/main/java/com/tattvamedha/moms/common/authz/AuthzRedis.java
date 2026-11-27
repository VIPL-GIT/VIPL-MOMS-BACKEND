package com.tattvamedha.moms.common.authz;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.KeyValue;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Optional Redis connection used for the shared authorization cache and the policy revision keys.
 *
 * <p>Redis is an accelerator, never the source of truth: every call has a short timeout and, after a failure,
 * Redis is skipped for a cool-down period. Callers then fall back to auth-service and a short local TTL.
 */
public class AuthzRedis implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AuthzRedis.class);

    /** Raises a revision key only upwards, so a late writer can never move it back to an older value. */
    private static final String SET_IF_GREATER =
            "local c = redis.call('GET', KEYS[1]) "
                    + "if (not c) or tonumber(c) < tonumber(ARGV[1]) then redis.call('SET', KEYS[1], ARGV[1]) return 1 end "
                    + "return 0";

    private final RedisClient client;
    private final Duration accessTtl;
    private final Duration coolDown;
    private volatile StatefulRedisConnection<String, String> connection;
    private volatile Instant skipUntil = Instant.EPOCH;
    private final AtomicLong failures = new AtomicLong();

    public AuthzRedis(String host, int port, String password, int database, Duration timeout, Duration accessTtl,
                      Duration coolDown) {
        RedisURI.Builder uri = RedisURI.builder().withHost(host).withPort(port).withDatabase(database)
                .withTimeout(timeout);
        if (password != null && !password.isBlank()) {
            uri.withPassword(password.toCharArray());
        }
        this.client = RedisClient.create(uri.build());
        this.client.setOptions(ClientOptions.builder()
                .autoReconnect(true)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
                .timeoutOptions(TimeoutOptions.enabled(timeout))
                .build());
        this.accessTtl = accessTtl;
        this.coolDown = coolDown;
    }

    public boolean available() {
        return Instant.now().isAfter(skipUntil);
    }

    public long failureCount() {
        return failures.get();
    }

    private RedisCommands<String, String> commands() {
        StatefulRedisConnection<String, String> c = connection;
        if (c == null || !c.isOpen()) {
            synchronized (this) {
                c = connection;
                if (c == null || !c.isOpen()) {
                    c = client.connect();
                    connection = c;
                }
            }
        }
        return c.sync();
    }

    private void failed(String operation, RuntimeException ex) {
        failures.incrementAndGet();
        skipUntil = Instant.now().plus(coolDown);
        log.warn("Authorization cache (Redis) unavailable during {}; using auth-service directly for {}s: {}",
                operation, coolDown.toSeconds(), ex.getClass().getSimpleName());
    }

    /** Current stamp for a user in an organisation, or empty when any revision key is missing or Redis is down. */
    public Optional<String> stamp(UUID userId, UUID tenantId) {
        if (!available()) {
            return Optional.empty();
        }
        try {
            List<KeyValue<String, String>> values = commands().mget(
                    AuthzKeys.revisionKey(AuthzKeys.GLOBAL),
                    AuthzKeys.revisionKey(AuthzKeys.tenant(tenantId)),
                    AuthzKeys.revisionKey(AuthzKeys.user(userId)));
            long[] r = new long[3];
            for (int i = 0; i < 3; i++) {
                KeyValue<String, String> kv = values.get(i);
                if (!kv.hasValue()) {
                    return Optional.empty();
                }
                r[i] = Long.parseLong(kv.getValue());
            }
            return Optional.of(AuthzKeys.stamp(r[0], r[1], r[2]));
        } catch (RuntimeException ex) {
            failed("revision lookup", ex);
            return Optional.empty();
        }
    }

    public Optional<EffectiveAccess> getAccess(UUID userId, UUID requestedHospitalId, String stamp) {
        if (!available()) {
            return Optional.empty();
        }
        try {
            String raw = commands().get(AuthzKeys.accessKey(userId, requestedHospitalId, stamp));
            return Optional.ofNullable(raw).map(AuthzRedis::decode);
        } catch (RuntimeException ex) {
            failed("cache read", ex);
            return Optional.empty();
        }
    }

    public void putAccess(EffectiveAccess access) {
        if (!available()) {
            return;
        }
        try {
            commands().setex(AuthzKeys.accessKey(access.userId(), access.requestedHospitalId(), access.stamp()),
                    accessTtl.toSeconds(), encode(access));
        } catch (RuntimeException ex) {
            failed("cache write", ex);
        }
    }

    /** Publishes revision values (scope key -> revision), only ever moving them forward. */
    public void publishRevisions(Map<String, Long> revisions) {
        if (revisions.isEmpty() || !available()) {
            return;
        }
        try {
            RedisCommands<String, String> cmd = commands();
            for (Map.Entry<String, Long> e : revisions.entrySet()) {
                cmd.eval(SET_IF_GREATER, ScriptOutputType.INTEGER,
                        new String[] {AuthzKeys.revisionKey(e.getKey())}, String.valueOf(e.getValue()));
            }
        } catch (RuntimeException ex) {
            failed("revision publish", ex);
        }
    }

    @Override
    public void close() {
        try {
            if (connection != null) {
                connection.close();
            }
        } finally {
            client.shutdown(Duration.ZERO, Duration.ofSeconds(1));
        }
    }

    // ------------------------------------------------------------------ compact wire format

    static String encode(EffectiveAccess a) {
        return String.join(";", "1", str(a.userId()), str(a.tenantId()), str(a.hospitalId()),
                str(a.requestedHospitalId()), String.valueOf(a.hospitalAuthorized()), a.stamp(),
                a.expiresAt() == null ? "" : String.valueOf(a.expiresAt().toEpochMilli()),
                String.valueOf(a.active()), String.join(",", a.roles()),
                String.join(",", a.authorizedHospitals().stream().map(UUID::toString).toList()),
                String.join(",", a.permissions()));
    }

    static EffectiveAccess decode(String raw) {
        String[] f = raw.split(";", -1);
        if (f.length != 12 || !"1".equals(f[0])) {
            throw new IllegalArgumentException("Unknown authorization cache format");
        }
        List<UUID> hospitals = new ArrayList<>();
        for (String s : list(f[10])) {
            hospitals.add(UUID.fromString(s));
        }
        return new EffectiveAccess(uuid(f[1]), uuid(f[2]), uuid(f[3]), uuid(f[4]), Boolean.parseBoolean(f[5]), f[6],
                new HashSet<>(list(f[11])), new HashSet<>(list(f[9])), hospitals,
                f[7].isEmpty() ? null : Instant.ofEpochMilli(Long.parseLong(f[7])), Boolean.parseBoolean(f[8]));
    }

    private static List<String> list(String s) {
        return s.isEmpty() ? List.of() : Arrays.asList(s.split(","));
    }

    private static String str(UUID id) {
        return id == null ? "" : id.toString();
    }

    private static UUID uuid(String s) {
        return s.isEmpty() ? null : UUID.fromString(s);
    }

    /** Builds the revision map for publishing. */
    public static Map<String, Long> revisions(long global, UUID tenantId, long tenant, UUID userId, long user) {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put(AuthzKeys.GLOBAL, global);
        m.put(AuthzKeys.tenant(tenantId), tenant);
        m.put(AuthzKeys.user(userId), user);
        return m;
    }
}

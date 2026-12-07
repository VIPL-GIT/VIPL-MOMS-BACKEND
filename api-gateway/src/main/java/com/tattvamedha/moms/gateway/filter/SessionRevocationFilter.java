package com.tattvamedha.moms.gateway.filter;

import com.tattvamedha.moms.gateway.exception.GatewayErrorResponseWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Stops access tokens of revoked sessions ("log out this / other / all devices", admin revoke, block)
 * at the gateway, so every service rejects them, not only auth-service.
 *
 * <p>An access token carries its {@code sessionId}. The gateway asks auth-service whether that session is still
 * active. For reads an active answer is cached for {@code moms.security.session-check.cache-seconds}; requests that
 * change data are always checked live. A signed-out answer is remembered for that token until it expires. Calls to
 * auth-service itself are skipped because it validates the session on every request. If auth-service cannot be
 * reached, changes are refused (503) and reads continue unless {@code moms.security.session-check.fail-closed=true}.</p>
 *
 * <p>Scale update (6 Dec 2026): auth-service writes every sign-out to Redis ({@code moms:session:revoked:<id>}) and
 * keeps a "feed is live" marker ({@code moms:session:revocations:ready}). While the marker is present one Redis read
 * answers the check, including for changes, so auth-service is not called on every request. Without the marker, or if
 * Redis does not answer within 300 ms, the live check above is used. {@code moms.security.session-check.redis=false}
 * turns the Redis answer off.</p>
 */
@Component
public class SessionRevocationFilter implements GlobalFilter, Ordered {
    private static final Logger log = LoggerFactory.getLogger(SessionRevocationFilter.class);
    private static final int MAX_ENTRIES = 50_000;

    private final WebClient webClient;
    private final GatewayErrorResponseWriter errors;
    private final boolean enabled;
    private final boolean failClosed;
    private final Duration activeTtl;
    private final Map<String, Instant> active = new ConcurrentHashMap<>();
    /** Sign-outs published by auth-service (6 Dec 2026); null = always ask auth-service. */
    private final org.springframework.data.redis.core.ReactiveStringRedisTemplate redis;
    static final String REVOKED_PREFIX = "moms:session:revoked:";
    static final String FEED_KEY = "moms:session:revocations:ready";
    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public SessionRevocationFilter(
            ObjectProvider<WebClient.Builder> builders,
            ObjectProvider<ReactorLoadBalancerExchangeFilterFunction> loadBalancer,
            GatewayErrorResponseWriter errors,
            @Value("${moms.security.session-check.enabled:true}") boolean enabled,
            @Value("${moms.security.session-check.fail-closed:false}") boolean failClosed,
            @Value("${moms.security.session-check.cache-seconds:20}") long cacheSeconds,
            @Value("${moms.security.session-check.auth-service-url:lb://auth-service}") String authServiceUrl,
            ObjectProvider<org.springframework.data.redis.core.ReactiveStringRedisTemplate> redis,
            @Value("${moms.security.session-check.redis:true}") boolean useRedis) {
        this.redis = useRedis ? redis.getIfAvailable() : null;
        // Spring Boot 4 moved WebClient auto-configuration to an optional module, so a
        // WebClient.Builder bean may not exist; fall back to a plain builder.
        WebClient.Builder b = builders.getIfAvailable(WebClient::builder).clone().baseUrl(authServiceUrl.replaceFirst("^lb://", "http://"));
        if (authServiceUrl.startsWith("lb://")) {
            ReactorLoadBalancerExchangeFilterFunction lb = loadBalancer.getIfAvailable();
            if (lb == null) {
                throw new IllegalStateException("lb:// auth-service URL needs Spring Cloud LoadBalancer");
            }
            b.filter(lb);
        }
        this.webClient = b.build();
        this.errors = errors;
        this.enabled = enabled;
        this.failClosed = failClosed;
        this.activeTtl = Duration.ofSeconds(Math.max(1, cacheSeconds));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 50;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (!enabled || path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/profile")
                || path.startsWith("/api/v1/admin/") || path.startsWith("/api/v1/rbac/")) {
            return chain.filter(exchange); // served by auth-service, which validates the session itself
        }
        // chain.filter(...) completes empty, so it must not sit before a switchIfEmpty: that ran the rest of the
        // chain a second time after the response had started, writing the body twice and cutting off large replies
        // (browser: ERR_INCOMPLETE_CHUNKED_ENCODING). Choose the path first, then run the chain exactly once.
        return exchange.getPrincipal()
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(auth -> check(exchange, auth, chain))
                .defaultIfEmpty(Mono.defer(() -> chain.filter(exchange)))
                .flatMap(next -> next);
    }

    private Mono<Void> check(ServerWebExchange exchange, JwtAuthenticationToken auth, GatewayFilterChain chain) {
        Object claim = auth.getToken().getClaims().get("sessionId");
        if (claim == null) {
            return chain.filter(exchange); // service tokens carry no session
        }
        String sessionId = claim.toString();
        // A "signed out" answer belongs to the token that received it. A session that is still active can be given
        // new tokens by a refresh, and those must not inherit a rejection meant for an older token (that kept a
        // correctly refreshed portal locked out until the old token expired).
        String tokenKey = fingerprint(auth.getToken().getTokenValue());
        boolean write = isWrite(exchange);
        Instant now = Instant.now();
        Instant revokedUntil = revoked.get(tokenKey);
        if (revokedUntil != null && revokedUntil.isAfter(now)) {
            return reject(exchange);
        }
        // Reads may use the short "still active" cache. Changes are always checked live, so nothing can be
        // created, changed or deleted with a session that was signed out a moment ago.
        Instant activeUntil = active.get(sessionId);
        if (!write && activeUntil != null && activeUntil.isAfter(now)) {
            return chain.filter(exchange);
        }
        Instant tokenExpiry = auth.getToken().getExpiresAt() == null ? now.plusSeconds(900) : auth.getToken().getExpiresAt();
        // Scale update (6 Dec 2026): auth-service publishes every sign-out to Redis and keeps a "feed is live"
        // marker. One Redis read answers most checks; without the marker, or if Redis fails, ask auth-service.
        Mono<Boolean> published = redis == null ? Mono.empty() : redis.opsForValue()
                .multiGet(java.util.List.of(REVOKED_PREFIX + sessionId, FEED_KEY))
                .timeout(Duration.ofMillis(300))
                .flatMap(values -> {
                    if (values.get(0) != null) {
                        return Mono.just(false);
                    }
                    return values.get(1) != null ? Mono.just(true) : Mono.<Boolean>empty();
                })
                .onErrorResume(error -> Mono.empty());
        return published
                .map(valid -> {
                    if (!valid) {
                        remember(revoked, tokenKey, tokenExpiry);
                        active.remove(sessionId);
                        return reject(exchange);
                    }
                    remember(active, sessionId, now.plus(activeTtl));
                    return chain.filter(exchange);
                })
                .switchIfEmpty(Mono.fromSupplier(() -> live(exchange, auth, chain, sessionId, tokenKey, tokenExpiry, write, now)))
                .flatMap(next -> next);
    }

    /** Asks auth-service whether the session is still active (no published answer available). */
    private Mono<Void> live(ServerWebExchange exchange, JwtAuthenticationToken auth, GatewayFilterChain chain, String sessionId,
                            String tokenKey, Instant tokenExpiry, boolean write, Instant now) {
        return webClient.get()
                .uri("/api/v1/auth/sessions/current/validate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + auth.getToken().getTokenValue())
                .retrieve()
                .toBodilessEntity()
                .timeout(Duration.ofSeconds(3))
                .map(ok -> true)
                .onErrorResume(error -> {
                    if (error instanceof WebClientResponseException response
                            && response.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                        remember(revoked, tokenKey, tokenExpiry);
                        active.remove(sessionId);
                        log.info("Rejected signed-out session sessionId={} method={} path={}", sessionId,
                                exchange.getRequest().getMethod(), exchange.getRequest().getPath());
                        return Mono.just(false);
                    }
                    log.warn("Session check unavailable sessionId={} write={} failClosed={} reason={}", sessionId, write,
                            failClosed, error.toString());
                    return Mono.empty(); // unknown
                })
                // Exactly one of the three paths runs the rest of the chain, exactly once (see filter()).
                .map(valid -> {
                    if (!valid) {
                        return reject(exchange);
                    }
                    remember(active, sessionId, now.plus(activeTtl));
                    return chain.filter(exchange);
                })
                .defaultIfEmpty(Mono.defer(() -> failClosed || write
                        ? errors.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SESSION_CHECK_UNAVAILABLE",
                                "Service unavailable", "Your session could not be verified. Please try again shortly.")
                        : chain.filter(exchange)))
                .flatMap(next -> next);
    }

    /** Requests that change data. */
    private static boolean isWrite(ServerWebExchange exchange) {
        HttpMethod method = exchange.getRequest().getMethod();
        return !(HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method) || HttpMethod.OPTIONS.equals(method));
    }

    /** A short, irreversible key for one access token (the token itself is never stored or logged). */
    private static String fingerprint(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Mono<Void> reject(ServerWebExchange exchange) {
        return errors.write(exchange, HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Unauthorized",
                "This session has been signed out. Sign in again.");
    }

    private static void remember(Map<String, Instant> map, String key, Instant until) {
        if (map.size() > MAX_ENTRIES) {
            Instant now = Instant.now();
            map.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
            if (map.size() > MAX_ENTRIES) map.clear();
        }
        map.put(key, until);
    }
}

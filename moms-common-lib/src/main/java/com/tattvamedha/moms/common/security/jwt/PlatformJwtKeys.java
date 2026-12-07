package com.tattvamedha.moms.common.security.jwt;

import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Public keys that verify user tokens signed by auth-service (RS256).
 *
 * <p>Keys come from a configured JWKS document ({@code moms.security.jwt.public-jwks}) and/or are fetched from
 * auth-service's {@code /.well-known/jwks.json}. A token signed with a key id that is not known yet triggers one
 * refetch (at most every {@code minRefresh}), so key rotation needs no restart. Only public keys are ever held here;
 * no service other than auth-service can sign a user token.</p>
 */
public class PlatformJwtKeys implements JWKSource<SecurityContext> {

    private static final Logger log = LoggerFactory.getLogger(PlatformJwtKeys.class);

    private final List<JWK> configured;
    private final Supplier<String> fetcher;
    private final Duration minRefresh;
    private volatile List<JWK> fetched = List.of();
    private volatile Instant lastFetch = Instant.EPOCH;
    private Clock clock = Clock.systemUTC();

    /**
     * @param staticJwks JWKS JSON from configuration, or null/blank
     * @param fetcher    returns the JWKS JSON of auth-service, or null when fetching is not available
     */
    public PlatformJwtKeys(String staticJwks, Supplier<String> fetcher, Duration minRefresh) {
        this.configured = parse(staticJwks);
        this.fetcher = fetcher;
        this.minRefresh = minRefresh;
    }

    void clock(Clock clock) {
        this.clock = clock;
    }

    @Override
    public List<JWK> get(JWKSelector selector, SecurityContext context) throws KeySourceException {
        List<JWK> hit = selector.select(new JWKSet(all()));
        if (!hit.isEmpty() || fetcher == null) {
            return hit;
        }
        // Fix (6 Dec 2026): several requests can meet a new key at once. Only one fetches; the others waited on the
        // lock and must look again afterwards instead of failing (that signed people out right after sign-in).
        refresh();
        return selector.select(new JWKSet(all()));
    }

    private List<JWK> all() {
        if (fetched.isEmpty()) {
            return configured;
        }
        List<JWK> out = new ArrayList<>(configured);
        out.addAll(fetched);
        return out;
    }

    /** Fetches auth-service's keys again unless that happened less than {@code minRefresh} ago. */
    synchronized boolean refresh() {
        Instant now = clock.instant();
        if (lastFetch.plus(minRefresh).isAfter(now)) {
            return false;
        }
        lastFetch = now;
        try {
            String json = fetcher.get();
            List<JWK> keys = parse(json);
            if (!keys.isEmpty()) {
                fetched = keys;
                log.info("Token verification keys loaded from auth-service count={}", keys.size());
                return true;
            }
        } catch (RuntimeException e) {
            log.warn("Token verification keys could not be fetched from auth-service: {}", e.getClass().getSimpleName());
        }
        // A failed fetch (auth-service still starting, not yet in the registry) may be tried again after 2 seconds.
        lastFetch = now.minus(minRefresh).plusSeconds(2);
        return false;
    }

    static List<JWK> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            // Never keep private parts, even if a misconfigured document contained them.
            return JWKSet.parse(json).toPublicJWKSet().getKeys();
        } catch (ParseException e) {
            throw new IllegalStateException("Token verification keys (JWKS) are not valid JSON Web Keys", e);
        }
    }
}

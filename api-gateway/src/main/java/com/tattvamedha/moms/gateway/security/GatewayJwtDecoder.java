package com.tattvamedha.moms.gateway.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Gateway token check, same rules as every service (security update, 6 Dec 2026): user tokens are RS256 signed by
 * auth-service and checked with its public keys; the shared secret only verifies service tokens limited to
 * {@code internal.service}; issuer, audience and time are checked. The public keys are fetched from auth-service
 * (or configured) and fetched again when a token names an unknown key id (at most every 30 seconds).
 */
public class GatewayJwtDecoder implements ReactiveJwtDecoder {

    private static final Logger log = LoggerFactory.getLogger(GatewayJwtDecoder.class);
    private static final Set<String> SHARED_KEY_AUTHORITIES = Set.of("internal.service");

    private final NimbusJwtDecoder delegate;
    private final Keys keys;

    public GatewayJwtDecoder(String staticJwks, Supplier<String> fetcher, String sharedSecret, String issuer, String audience,
                             boolean legacyUserHs256) {
        this.keys = new Keys(staticJwks, fetcher);
        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        JWSVerificationKeySelector<SecurityContext> rsa = new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys);
        List<Key> shared = List.of(new SecretKeySpec(sharedSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        processor.setJWSKeySelector((header, ctx) -> JWSAlgorithm.RS256.equals(header.getAlgorithm())
                ? rsa.selectJWSKeys(header, ctx)
                : JWSAlgorithm.HS256.equals(header.getAlgorithm()) ? shared : List.of());
        processor.setJWTClaimsSetVerifier((claims, ctx) -> {
        });
        this.delegate = new NimbusJwtDecoder(processor);
        OAuth2TokenValidator<Jwt> audienceCheck = jwt -> jwt.getAudience() != null && jwt.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Required audience is missing", null));
        OAuth2TokenValidator<Jwt> sharedKeyPolicy = jwt -> {
            if (!"HS256".equals(String.valueOf(jwt.getHeaders().get("alg"))) || legacyUserHs256) {
                return OAuth2TokenValidatorResult.success();
            }
            boolean service = "SERVICE".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("tokenType")));
            boolean onlyInternal = jwt.getClaims().get("authorities") instanceof Collection<?> c && !c.isEmpty()
                    && c.stream().allMatch(a -> SHARED_KEY_AUTHORITIES.contains(String.valueOf(a)));
            return service && onlyInternal ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "This token type must be signed by the sign-in service", null));
        };
        delegate.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), audienceCheck,
                sharedKeyPolicy));
    }

    @Override
    public Mono<Jwt> decode(String token) throws JwtException {
        // Signature checks are CPU work; a key fetch (rare) blocks, so run off the event loop.
        return Mono.fromCallable(() -> delegate.decode(token)).subscribeOn(Schedulers.boundedElastic());
    }

    /** Public keys: configured ones plus auth-service's, fetched again on an unknown key id. */
    static final class Keys implements JWKSource<SecurityContext> {
        private final List<JWK> configured;
        private final Supplier<String> fetcher;
        private volatile List<JWK> fetched = List.of();
        private volatile Instant lastFetch = Instant.EPOCH;

        Keys(String staticJwks, Supplier<String> fetcher) {
            this.configured = parse(staticJwks);
            this.fetcher = fetcher;
        }

        @Override
        public List<JWK> get(com.nimbusds.jose.jwk.JWKSelector selector, SecurityContext context) {
            List<JWK> hit = selector.select(new JWKSet(all()));
            if (!hit.isEmpty() || fetcher == null) {
                return hit;
            }
            // Fix (6 Dec 2026): when several requests meet a new key together, one fetches and the others wait on the
            // lock; they must look again afterwards instead of failing (that signed people out right after sign-in).
            refresh();
            return selector.select(new JWKSet(all()));
        }

        private List<JWK> all() {
            if (fetched.isEmpty()) {
                return configured;
            }
            List<JWK> out = new java.util.ArrayList<>(configured);
            out.addAll(fetched);
            return out;
        }

        private synchronized boolean refresh() {
            Instant now = Instant.now();
            if (lastFetch.plus(Duration.ofSeconds(30)).isAfter(now)) {
                return false;
            }
            lastFetch = now;
            try {
                List<JWK> keys = parse(fetcher.get());
                if (!keys.isEmpty()) {
                    fetched = keys;
                    log.info("Gateway token verification keys loaded count={}", keys.size());
                    return true;
                }
            } catch (RuntimeException e) {
                log.warn("Gateway could not fetch token verification keys: {}", e.getClass().getSimpleName());
            }
            lastFetch = now.minusSeconds(28); // failed: may be tried again after 2 seconds
            return false;
        }

        static List<JWK> parse(String json) {
            if (json == null || json.isBlank()) {
                return List.of();
            }
            try {
                return JWKSet.parse(json).toPublicJWKSet().getKeys();
            } catch (java.text.ParseException e) {
                throw new IllegalStateException("Token verification keys (JWKS) are not valid", e);
            }
        }
    }
}

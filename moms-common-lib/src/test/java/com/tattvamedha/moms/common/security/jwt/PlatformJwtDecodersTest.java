package com.tattvamedha.moms.common.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class PlatformJwtDecodersTest {

    static final String SECRET = "unit-test-shared-service-key-0123456789abcdef";

    static RSAKey rsa(String kid) throws Exception {
        return new RSAKeyGenerator(2048).keyID(kid).generate();
    }

    static JwtClaimsSet.Builder claims(String audience) {
        return JwtClaimsSet.builder().issuer("moms-auth-service").audience(List.of(audience)).subject("u1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300));
    }

    static String rs(RSAKey key, JwtClaimsSet c) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)))
                .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), c)).getTokenValue();
    }

    static String hs(JwtClaimsSet c) {
        var k = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return new NimbusJwtEncoder(new ImmutableSecret<>(k))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), c)).getTokenValue();
    }

    NimbusJwtDecoder decoder(RSAKey trusted, boolean legacy) {
        return PlatformJwtDecoders.create(new PlatformJwtKeys(new JWKSet(trusted.toPublicJWK()).toString(), null, Duration.ofSeconds(1)),
                SECRET, "moms-auth-service", "moms-platform", legacy);
    }

    @Test
    void userTokensMustBeSignedByAuthServicesKey() throws Exception {
        RSAKey auth = rsa("auth");
        NimbusJwtDecoder d = decoder(auth, false);
        assertThat(d.decode(rs(auth, claims("moms-platform").claim("authorities", List.of("platform.user.manage")).build()))
                .getClaimAsStringList("authorities")).containsExactly("platform.user.manage");
        // A different key (an attacker's) is refused.
        assertThatThrownBy(() -> d.decode(rs(rsa("auth"), claims("moms-platform").build()))).isInstanceOf(JwtException.class);
        // The shared key cannot make a user token.
        assertThatThrownBy(() -> d.decode(hs(claims("moms-platform").claim("authorities", List.of("platform.user.manage")).build())))
                .isInstanceOf(JwtException.class).hasMessageContaining("sign-in service");
    }

    @Test
    void sharedKeyServiceTokensCarryOnlyTheInternalAuthority() throws Exception {
        NimbusJwtDecoder d = decoder(rsa("auth"), false);
        assertThat(d.decode(hs(claims("moms-platform").claim("tokenType", "SERVICE").claim("authorities", List.of("internal.service")).build())))
                .isNotNull();
        assertThatThrownBy(() -> d.decode(hs(claims("moms-platform").claim("tokenType", "SERVICE")
                .claim("authorities", List.of("internal.service", "billing.refund.approve")).build()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> d.decode(hs(claims("moms-platform").claim("tokenType", "SERVICE").build()))).isInstanceOf(JwtException.class);
    }

    @Test
    void issuerAudienceExpiryAndAlgorithmNoneAreChecked() throws Exception {
        RSAKey auth = rsa("auth");
        NimbusJwtDecoder d = decoder(auth, false);
        assertThatThrownBy(() -> d.decode(rs(auth, claims("other-audience").build()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> d.decode(rs(auth, JwtClaimsSet.builder().issuer("someone").audience(List.of("moms-platform"))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> d.decode(rs(auth, claims("moms-platform").issuedAt(Instant.now().minusSeconds(900))
                .expiresAt(Instant.now().minusSeconds(600)).build()))).isInstanceOf(JwtException.class);
        String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(("{\"iss\":\"moms-auth-service\",\"aud\":[\"moms-platform\"],\"sub\":\"x\",\"exp\":"
                + (Instant.now().getEpochSecond() + 300) + "}").getBytes(StandardCharsets.UTF_8)) + ".";
        assertThatThrownBy(() -> d.decode(none)).isInstanceOf(JwtException.class);
    }

    @Test
    void unknownKeyIdsFetchTheKeysAgainSoRotationNeedsNoRestart() throws Exception {
        RSAKey oldKey = rsa("k1");
        RSAKey newKey = rsa("k2");
        AtomicInteger fetches = new AtomicInteger();
        PlatformJwtKeys keys = new PlatformJwtKeys(null, () -> {
            fetches.incrementAndGet();
            return new JWKSet(List.of(oldKey.toPublicJWK(), newKey.toPublicJWK())).toString();
        }, Duration.ofMinutes(1));
        NimbusJwtDecoder d = PlatformJwtDecoders.create(keys, SECRET, "moms-auth-service", "moms-platform", false);
        assertThat(d.decode(rs(newKey, claims("moms-platform").build()))).isNotNull();
        assertThat(d.decode(rs(oldKey, claims("moms-platform").build()))).isNotNull();
        assertThat(fetches.get()).isEqualTo(1);
        // Unknown key again within the refresh interval: no extra fetch (no fetch storm), token refused.
        assertThatThrownBy(() -> d.decode(rs(rsa("k3"), claims("moms-platform").build()))).isInstanceOf(JwtException.class);
        assertThat(fetches.get()).isEqualTo(1);
    }

    @Test
    void privateKeyPartsAreNeverKept() throws Exception {
        RSAKey full = rsa("auth");
        assertThat(PlatformJwtKeys.parse(new JWKSet(full).toString(false))).allMatch(k -> !k.isPrivate());
    }

    @Test
    void legacyModeIsOnlyForTests() throws Exception {
        assertThat(decoder(rsa("auth"), true).decode(hs(claims("moms-platform").claim("authorities", List.of("x")).build()))).isNotNull();
    }

    /** Regression (6 Dec 2026): the first requests after sign-in arrive together; all must pass, not only one. */
    @Test
    void requestsThatMeetANewKeyTogetherAllPass() throws Exception {
        RSAKey key = rsa("fresh");
        AtomicInteger fetches = new AtomicInteger();
        PlatformJwtKeys keys = new PlatformJwtKeys(null, () -> {
            fetches.incrementAndGet();
            try {
                Thread.sleep(300); // a slow fetch, so the other requests wait for it
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new JWKSet(key.toPublicJWK()).toString();
        }, Duration.ofSeconds(30));
        NimbusJwtDecoder d = PlatformJwtDecoders.create(keys, SECRET, "moms-auth-service", "moms-platform", false);
        String token = rs(key, claims("moms-platform").build());
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<Object>> results = pool.invokeAll(java.util.Collections.nCopies(8,
                    (java.util.concurrent.Callable<Object>) () -> d.decode(token)));
            for (var r : results) {
                assertThat(r.get()).isNotNull();
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(fetches.get()).isEqualTo(1);
    }

    @Test
    void aFailedFetchIsTriedAgainSoon() throws Exception {
        RSAKey key = rsa("k");
        AtomicInteger calls = new AtomicInteger();
        PlatformJwtKeys keys = new PlatformJwtKeys(null, () -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("auth-service not registered yet");
            }
            return new JWKSet(key.toPublicJWK()).toString();
        }, Duration.ofSeconds(30));
        NimbusJwtDecoder d = PlatformJwtDecoders.create(keys, SECRET, "moms-auth-service", "moms-platform", false);
        String token = rs(key, claims("moms-platform").build());
        assertThatThrownBy(() -> d.decode(token)).isInstanceOf(JwtException.class);
        Thread.sleep(2_100);
        assertThat(d.decode(token)).isNotNull();
    }
}

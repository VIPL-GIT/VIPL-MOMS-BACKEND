package com.tattvamedha.moms.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import reactor.core.publisher.Flux;

/** Regression (6 Dec 2026): staff were signed out right after signing in when the first requests arrived together. */
class GatewayJwtDecoderTest {

    @Test
    void requestsThatMeetANewKeyTogetherAllPass() throws Exception {
        RSAKey key = new RSAKeyGenerator(2048).keyID("fresh").generate();
        AtomicInteger fetches = new AtomicInteger();
        GatewayJwtDecoder decoder = new GatewayJwtDecoder(null, () -> {
            fetches.incrementAndGet();
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new JWKSet(key.toPublicJWK()).toString();
        }, "unit-test-shared-service-key-0123456789abcdef", "moms-auth-service", "moms-platform", false);
        String token = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key))).encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(),
                JwtClaimsSet.builder().issuer("moms-auth-service").audience(List.of("moms-platform")).subject("u1")
                        .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build())).getTokenValue();

        List<Jwt> decoded = Flux.range(0, 6).flatMap(i -> decoder.decode(token)).collectList().block();

        assertThat(decoded).hasSize(6);
        assertThat(fetches.get()).isEqualTo(1);
    }
}

package com.tattvamedha.moms.hospital.security;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class JwtActorResolverTest {

    private final JwtActorResolver resolver = new JwtActorResolver();

    @Test
    void recognizesPrimeUserTypeWhenLegacyBooleanClaimIsAbsent() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("userType", "PRIME_SUPER_ADMIN")
                .build();

        JwtAuthenticationToken authentication = new JwtAuthenticationToken(
                jwt,
                List.of(new SimpleGrantedAuthority("hospital.read"))
        );

        assertTrue(resolver.resolve(authentication).primeSuperAdmin());
    }
}

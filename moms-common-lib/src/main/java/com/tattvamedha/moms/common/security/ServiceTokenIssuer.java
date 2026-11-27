package com.tattvamedha.moms.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Mints short-lived service-account tokens for service-to-service calls (tokenType=SERVICE, authority
 * {@code internal.service}). Tokens carry no user identity and no tenant claim; the caller states the
 * tenant/hospital explicitly via scope headers, which only service tokens are allowed to do.
 *
 * <p>Security note: MOMS currently uses a shared HS256 secret (existing auth-service design). Any holder of the
 * secret can mint tokens, so the secret must be protected like a private key. Migrating auth-service to RS256 /
 * JWKS with per-service client credentials is the recommended hardening step.
 */
public class ServiceTokenIssuer {

    public static final String INTERNAL_AUTHORITY = "internal.service";

    private final NimbusJwtEncoder encoder;
    private final String serviceName;
    private final String issuer;
    private final List<String> audiences;
    private final Duration validity = Duration.ofMinutes(5);

    private volatile String cachedToken;
    private volatile Instant cachedUntil = Instant.EPOCH;

    public ServiceTokenIssuer(String secret, String serviceName, String issuer, List<String> audiences) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.serviceName = serviceName;
        this.issuer = issuer;
        this.audiences = List.copyOf(audiences);
    }

    public String token() {
        Instant now = Instant.now();
        if (cachedToken != null && now.isBefore(cachedUntil)) {
            return cachedToken;
        }
        synchronized (this) {
            if (cachedToken != null && now.isBefore(cachedUntil)) {
                return cachedToken;
            }
            Instant expires = now.plus(validity);
            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer(issuer)
                    .issuedAt(now)
                    .expiresAt(expires)
                    .subject(UUID.nameUUIDFromBytes(("service:" + serviceName).getBytes(StandardCharsets.UTF_8)).toString())
                    .audience(audiences)
                    .id(UUID.randomUUID().toString())
                    .claim("tokenType", "SERVICE")
                    .claim("sourceService", serviceName)
                    .claim("username", "svc-" + serviceName)
                    .claim("authorities", List.of(INTERNAL_AUTHORITY))
                    .build();
            String value = encoder.encode(JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims)).getTokenValue();
            cachedToken = value;
            cachedUntil = expires.minusSeconds(60);
            return value;
        }
    }
}

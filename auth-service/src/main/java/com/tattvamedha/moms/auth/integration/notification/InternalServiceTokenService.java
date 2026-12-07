package com.tattvamedha.moms.auth.integration.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

/** Creates least-privilege, short-lived service JWTs for Notification Service. */
@Service
public class InternalServiceTokenService {
    private final JwtEncoder encoder;
    private final long ttlSeconds;
    private final String audience;

    public InternalServiceTokenService(
            JwtEncoder encoder,
            @Value("${moms.services.notification.service-token-ttl-seconds:120}") long ttlSeconds,
            @Value("${moms.services.notification.audience:notification-service}") String audience) {
        this.encoder = encoder;
        this.ttlSeconds = ttlSeconds;
        this.audience = audience;
    }

    public String notificationSendToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("moms-auth-service")
                .subject("auth-service")
                .audience(List.of(audience))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(ttlSeconds))
                .id(UUID.randomUUID().toString())
                .claim("tokenType", "SERVICE")
                .claim("sourceService", "auth-service")
                .claim("authorities", List.of(
                        "notification.send",
                        "notification.preference.bypass"))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** Service-to-service token for notification-service's /internal/ endpoints (device revocation). */
    public String internalToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("moms-auth-service")
                .subject("auth-service")
                .audience(List.of(audience))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(ttlSeconds))
                .id(UUID.randomUUID().toString())
                .claim("tokenType", "SERVICE")
                .claim("sourceService", "auth-service")
                .claim("authorities", List.of("internal.service"))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

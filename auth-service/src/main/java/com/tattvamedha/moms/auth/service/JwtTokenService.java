package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

/** Issues short-lived access JWTs. */
@Service
public class JwtTokenService {
    private static final Logger log =
            LoggerFactory.getLogger(JwtTokenService.class);

    private final JwtEncoder encoder;
    private final Duration validity;

    public JwtTokenService(
            JwtEncoder encoder,
            AuthSecurityProperties properties) {
        this.encoder = encoder;
        this.validity =
                Duration.ofMinutes(
                        properties.getAccessTokenMinutes());
    }

    public IssuedAccessToken issue(
            UserAccount user,
            UUID sessionId,
            LoginMethod method,
            Set<String> authorities) {
        return issue(user, sessionId, method, authorities, Instant.now());
    }

    /**
     * Issues an access token while retaining the session's original authentication time.
     * Refresh-token rotation must not make an old login look recently reauthenticated.
     */
    public IssuedAccessToken issue(
            UserAccount user,
            UUID sessionId,
            LoginMethod method,
            Set<String> authorities,
            Instant authenticatedAt) {
        Instant now = Instant.now();
        Instant effectiveAuthenticationTime = authenticatedAt == null ? now : authenticatedAt;
        Instant expiresAt = now.plus(validity);

        Set<String> roleCodes = new TreeSet<>();
        authorities.stream()
                .filter(authority -> authority != null && authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .forEach(roleCodes::add);

        JwtClaimsSet.Builder claims =
                JwtClaimsSet.builder()
                        .issuer("moms-auth-service")
                        .issuedAt(now)
                        .expiresAt(expiresAt)
                        .subject(user.getId().toString())
                        .audience(List.of("moms-platform", "notification-service", "tenant-service", "hospital-service"))
                        .id(UUID.randomUUID().toString())
                        .claim("username", user.getUsername())
                        // Shown as the person's name on records they sign (e.g. "verified by"), never the username.
                        .claim("displayName", user.getDisplayName() == null ? user.getUsername() : user.getDisplayName())
                        .claim("userType", user.getUserType().name())
                        .claim("sessionId", sessionId.toString())
                        .claim("authTime", effectiveAuthenticationTime.getEpochSecond())
                        .claim("loginMethod", method.name())
                        .claim("emailVerified", user.isEmailVerified())
                        .claim("mobileVerified", user.isMobileVerified())
                        .claim("primeSuperAdmin", user.isPrimeSuperAdmin())
                        .claim("roles", roleCodes)
                        .claim("authorities", authorities)
                        .claim("webAccessEnabled", user.isWebAccessEnabled())
                        .claim("mobileAccessEnabled", user.isMobileAccessEnabled());

        if (user.getPersonId() != null) {
            claims.claim(
                    "personId",
                    user.getPersonId().toString());
        }

        if (user.getStaffId() != null) {
            claims.claim(
                    "staffId",
                    user.getStaffId().toString());
        }

        if (user.getOrganizationId() != null) {
            claims.claim(
                    "organizationId",
                    user.getOrganizationId().toString());
        }

        if (user.getPrimaryHospitalId() != null) {
            claims.claim(
                    "hospitalId",
                    user.getPrimaryHospitalId().toString());
        }

        if (user.getPrimaryDepartmentId() != null) {
            claims.claim(
                    "departmentId",
                    user.getPrimaryDepartmentId().toString());
        }

        JwsHeader headers =
                JwsHeader.with(SignatureAlgorithm.RS256)
                        .type("JWT")
                        .build();

        String token =
                encoder.encode(
                                JwtEncoderParameters.from(
                                        headers,
                                        claims.build()))
                        .getTokenValue();

        log.debug(
                "Issued access token userId={} sessionId={} method={}",
                user.getId(),
                sessionId,
                method);

        return new IssuedAccessToken(token, expiresAt);
    }

    public record IssuedAccessToken(
            String value,
            Instant expiresAt) { }
}

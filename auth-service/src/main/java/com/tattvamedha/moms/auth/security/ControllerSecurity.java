package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.exception.AuthenticationFailedException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Safe helpers for authenticated JWT subject, session, scope and recent-authentication claims. */
public final class ControllerSecurity {
    private ControllerSecurity() { }

    public static UUID actorId(Authentication authentication) {
        JwtAuthenticationToken jwt = jwt(authentication);
        try {
            return UUID.fromString(jwt.getToken().getSubject());
        } catch (IllegalArgumentException ex) {
            throw new AuthenticationFailedException("Authenticated user identifier is invalid");
        }
    }

    public static UUID sessionId(Authentication authentication) {
        Object value = jwt(authentication).getToken().getClaim("sessionId");
        try {
            return UUID.fromString(value == null ? "" : value.toString());
        } catch (RuntimeException ex) {
            throw new AuthenticationFailedException("Authenticated session identifier is invalid");
        }
    }

    public static RoleAssignmentContext roleAssignmentContext(Authentication authentication) {
        JwtAuthenticationToken token = jwt(authentication);
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .collect(Collectors.toUnmodifiableSet());
        return new RoleAssignmentContext(
                actorId(authentication),
                optionalUuidClaim(token, "organizationId"),
                optionalUuidClaim(token, "hospitalId"),
                Boolean.TRUE.equals(token.getToken().getClaimAsBoolean("primeSuperAdmin")),
                authorities);
    }

    public static void requireRecentAuthentication(Authentication authentication, long minutes) {
        Object value = jwt(authentication).getToken().getClaim("authTime");
        if (value == null) {
            throw new com.tattvamedha.moms.auth.exception.RecentAuthenticationRequiredException();
        }
        long epoch;
        try {
            epoch = value instanceof Number number
                    ? number.longValue()
                    : Long.parseLong(value.toString());
        } catch (RuntimeException ex) {
            throw new InvalidRequestException("Recent authentication claim is invalid");
        }
        if (Instant.ofEpochSecond(epoch)
                .plusSeconds(Math.max(1, minutes) * 60)
                .isBefore(Instant.now())) {
            throw new com.tattvamedha.moms.auth.exception.RecentAuthenticationRequiredException();
        }
    }

    private static UUID optionalUuidClaim(JwtAuthenticationToken token, String claimName) {
        Object value = token.getToken().getClaim(claimName);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ex) {
            throw new AuthenticationFailedException(
                    "Authenticated " + claimName + " claim is invalid");
        }
    }

    private static JwtAuthenticationToken jwt(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwt
                && authentication.isAuthenticated()) {
            return jwt;
        }
        throw new AuthenticationFailedException("Authentication is required");
    }
}

package com.tattvamedha.moms.tenant.security;

import com.tattvamedha.moms.tenant.exception.ForbiddenOperationException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class JwtActorResolver {
    public CurrentActor resolve(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token)
                || !authentication.isAuthenticated()) {
            throw new ForbiddenOperationException("Authentication is required");
        }
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toUnmodifiableSet());
        return new CurrentActor(
                uuid(token.getToken().getSubject(), "subject"),
                optionalUuid(token.getToken().getClaim("organizationId"), "organizationId"),
                optionalUuid(token.getToken().getClaim("hospitalId"), "hospitalId"),
                Boolean.TRUE.equals(token.getToken().getClaimAsBoolean("primeSuperAdmin")),
                authorities);
    }

    private UUID uuid(Object value, String name) {
        try { return UUID.fromString(value.toString()); }
        catch (RuntimeException ex) {
            throw new ForbiddenOperationException("Your session is not valid. Please sign in again.");
        }
    }
    private UUID optionalUuid(Object value, String name) {
        return value == null || value.toString().isBlank() ? null : uuid(value, name);
    }
}

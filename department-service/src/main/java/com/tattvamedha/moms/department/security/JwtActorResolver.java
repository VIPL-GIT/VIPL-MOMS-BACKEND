package com.tattvamedha.moms.department.security;

import com.tattvamedha.moms.department.exception.ForbiddenOperationException;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class JwtActorResolver {
    public CurrentActor resolve(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token) || !authentication.isAuthenticated()) {
            throw new ForbiddenOperationException("Authentication is required");
        }
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .collect(Collectors.toUnmodifiableSet());
        boolean prime = booleanClaim(token.getToken().getClaim("primeSuperAdmin"))
                || isPrimeUserType(token.getToken().getClaim("userType"))
                || containsPrimeRole(token.getToken().getClaim("roles"));
        return new CurrentActor(
                uuid(token.getToken().getSubject(), "subject"),
                optional(token.getToken().getClaim("organizationId"), "organizationId"),
                optionalHospitalId(token),
                prime,
                authorities
        );
    }

    private UUID optionalHospitalId(JwtAuthenticationToken token) {
        Object value = token.getToken().getClaim("hospitalId");
        if (value == null) value = token.getToken().getClaim("primaryHospitalId");
        return optional(value, "hospitalId");
    }
    private boolean booleanClaim(Object value) { return Boolean.TRUE.equals(value) || value != null && "true".equalsIgnoreCase(value.toString().trim()); }
    private boolean isPrimeUserType(Object value) {
        if (value == null) return false;
        String normalized = value.toString().trim().toUpperCase(Locale.ROOT);
        return normalized.equals("PRIME_SUPER_ADMIN") || normalized.equals("PLATFORM_ADMIN") || normalized.equals("SUPER_ADMIN")
                || normalized.equals("ROLE_PRIME_SUPER_ADMIN") || normalized.equals("ROLE_PLATFORM_ADMIN") || normalized.equals("ROLE_SUPER_ADMIN");
    }
    private boolean containsPrimeRole(Object value) {
        if (value == null) return false;
        if (value instanceof Collection<?> collection) return collection.stream().anyMatch(this::isPrimeUserType);
        for (String role : value.toString().split("[,\\s]+")) if (isPrimeUserType(role)) return true;
        return false;
    }
    private UUID uuid(Object value, String claimName) {
        if (value == null) throw new ForbiddenOperationException("Your session is not valid. Please sign in again.");
        try { return UUID.fromString(value.toString()); }
        catch (RuntimeException ex) { throw new ForbiddenOperationException("Invalid JWT " + claimName); }
    }
    private UUID optional(Object value, String claimName) { return value == null || value.toString().isBlank() ? null : uuid(value, claimName); }
}

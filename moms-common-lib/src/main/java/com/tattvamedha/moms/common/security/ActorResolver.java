package com.tattvamedha.moms.common.security;

import com.tattvamedha.moms.common.exception.MomsException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Converts the verified JWT in the security context into a {@link CurrentActor}. Accepts the claim variants that
 * auth-service has emitted during its evolution (primeSuperAdmin flag, privileged userType or role).
 */
public final class ActorResolver {

    private static final Set<String> PRIME_MARKERS = Set.of(
            "PRIME_SUPER_ADMIN", "PLATFORM_ADMIN", "SUPER_ADMIN",
            "ROLE_PRIME_SUPER_ADMIN", "ROLE_PLATFORM_ADMIN", "ROLE_SUPER_ADMIN");

    private ActorResolver() {
    }

    public static CurrentActor current() {
        return currentOptional().orElseThrow(() ->
                new MomsException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required."));
    }

    public static Optional<CurrentActor> currentOptional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token) || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        return Optional.of(fromJwt(token.getToken(), authentication.getAuthorities()));
    }

    /**
     * The signed-in person's name for records they sign ("verified by …", "performed by …"). Uses the token's
     * displayName; tokens issued before it existed fall back to the username.
     */
    public static String currentDisplayName() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            String name = token.getToken().getClaimAsString("displayName");
            if (name != null && !name.isBlank()) {
                return name.trim();
            }
        }
        return currentOptional().map(CurrentActor::username).orElse(null);
    }

    /** UUID of the current user for audit columns, or {@code null} for unauthenticated/system work. */
    public static UUID currentUserIdOrNull() {
        return currentOptional().map(CurrentActor::userId).orElse(null);
    }

    static CurrentActor fromJwt(Jwt jwt, Collection<? extends GrantedAuthority> granted) {
        Set<String> authorities = granted.stream().map(GrantedAuthority::getAuthority)
                .collect(Collectors.toUnmodifiableSet());
        Set<String> roles = stringSet(jwt.getClaim("roles"));
        boolean service = "SERVICE".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("tokenType")));
        boolean prime = !service && (truthy(jwt.getClaim("primeSuperAdmin"))
                || PRIME_MARKERS.contains(upper(jwt.getClaim("userType")))
                || roles.stream().map(r -> r.toUpperCase(Locale.ROOT)).anyMatch(PRIME_MARKERS::contains));
        Object hospital = jwt.getClaims().get("hospitalId");
        if (hospital == null) {
            hospital = jwt.getClaims().get("primaryHospitalId");
        }
        return new CurrentActor(
                uuid(jwt.getSubject(), "subject"),
                jwt.getClaimAsString("username"),
                optionalUuid(jwt.getClaims().get("organizationId"), "organizationId"),
                optionalUuid(hospital, "hospitalId"),
                optionalUuid(jwt.getClaims().get("departmentId"), "departmentId"),
                optionalUuid(jwt.getClaims().get("staffId"), "staffId"),
                optionalUuid(jwt.getClaims().get("personId"), "personId"),
                prime,
                service,
                service ? jwt.getClaimAsString("sourceService") : null,
                Set.copyOf(roles),
                authorities);
    }

    private static Set<String> stringSet(Object value) {
        Set<String> out = new LinkedHashSet<>();
        if (value instanceof Collection<?> c) {
            c.forEach(v -> out.add(String.valueOf(v)));
        } else if (value != null) {
            for (String s : value.toString().split("[,\\s]+")) {
                if (!s.isBlank()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private static boolean truthy(Object v) {
        return Boolean.TRUE.equals(v) || (v != null && "true".equalsIgnoreCase(v.toString().trim()));
    }

    private static String upper(Object v) {
        return v == null ? "" : v.toString().trim().toUpperCase(Locale.ROOT);
    }

    private static UUID uuid(Object value, String claim) {
        try {
            return UUID.fromString(String.valueOf(value));
        } catch (RuntimeException ex) {
            throw new MomsException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "The access token is invalid (" + claim + ").");
        }
    }

    private static UUID optionalUuid(Object value, String claim) {
        return value == null || value.toString().isBlank() ? null : uuid(value, claim);
    }
}

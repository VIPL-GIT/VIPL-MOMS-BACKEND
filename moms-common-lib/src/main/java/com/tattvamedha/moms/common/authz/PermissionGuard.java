package com.tattvamedha.moms.common.authz;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Capability checks for method security, exposed as the {@code permissionGuard} bean:
 * <pre>@PreAuthorize("@permissionGuard.hasPermission(authentication, 'treatment.prescribe', #hospitalId)")</pre>
 * The hospital variant evaluates the permission for that hospital (never reusing another hospital's set) and
 * requires the user to be authorised to work there.
 */
public class PermissionGuard {

    private final EffectiveAccessCache cache;

    public PermissionGuard(EffectiveAccessCache cache) {
        this.cache = cache;
    }

    public boolean hasPermission(Authentication authentication, String permission) {
        if (authentication == null || !authentication.isAuthenticated() || permission == null) {
            return false;
        }
        for (GrantedAuthority a : authentication.getAuthorities()) {
            if (permission.equals(a.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    public boolean hasPermission(Authentication authentication, String permission, UUID hospitalId) {
        if (hospitalId == null || cache == null || !(authentication instanceof JwtAuthenticationToken jwt)
                || "SERVICE".equalsIgnoreCase(String.valueOf(jwt.getToken().getClaims().get("tokenType")))) {
            return hasPermission(authentication, permission);
        }
        EffectiveAccess current = AuthzContext.current().orElse(null);
        if (current != null && hospitalId.equals(current.hospitalId()) && current.hospitalAuthorized()) {
            return hasPermission(authentication, permission);
        }
        EffectiveAccess other = cache.get(UUID.fromString(jwt.getToken().getSubject()), hospitalId);
        return other.active() && other.hospitalAuthorized() && hospitalId.equals(other.hospitalId())
                && other.has(permission);
    }
}

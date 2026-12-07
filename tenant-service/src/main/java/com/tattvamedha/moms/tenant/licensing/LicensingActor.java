package com.tattvamedha.moms.tenant.licensing;

import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Who is acting, for history and audit: a signed-in user, or a service (hospital-service, the daily job). */
public record LicensingActor(UUID userId, String name, UUID organizationId, boolean platform) {

    public static final LicensingActor SYSTEM = new LicensingActor(null, "MOMS (automatic)", null, true);

    public static LicensingActor current() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken t)) return SYSTEM;
        var jwt = t.getToken();
        UUID id = null;
        try {
            id = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ignored) {
            // a service token: the subject is the service name
        }
        String name = jwt.getClaimAsString("displayName");
        if (name == null || name.isBlank()) name = jwt.getClaimAsString("username");
        if (name == null || name.isBlank()) name = jwt.getSubject();
        UUID org = null;
        Object o = jwt.getClaims().get("organizationId");
        if (o != null && !o.toString().isBlank()) {
            try {
                org = UUID.fromString(o.toString());
            } catch (RuntimeException ignored) {
                // no organisation
            }
        }
        boolean platform = Boolean.TRUE.equals(jwt.getClaimAsBoolean("primeSuperAdmin")) || org == null;
        return new LicensingActor(id, name, org, platform);
    }

    /** A service acting for a named person (hospital-service passes the user who created the hospital). */
    public LicensingActor onBehalfOf(UUID user, String userName) {
        return new LicensingActor(user == null ? userId : user, userName == null || userName.isBlank() ? name : userName, organizationId, platform);
    }
}

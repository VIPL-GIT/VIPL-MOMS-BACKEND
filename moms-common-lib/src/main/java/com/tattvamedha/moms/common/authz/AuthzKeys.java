package com.tattvamedha.moms.common.authz;

import java.util.UUID;

/** Revision keys and cache keys shared by auth-service (writer) and every resource server (reader). */
public final class AuthzKeys {

    public static final String PREFIX = "moms:authz:";
    public static final String GLOBAL = "global";

    /** Response header carrying the policy stamp the request was authorised with. */
    public static final String STAMP_HEADER = "X-Authz-Stamp";

    private AuthzKeys() {
    }

    public static String tenant(UUID tenantId) {
        return "tenant:" + (tenantId == null ? "-" : tenantId);
    }

    public static String user(UUID userId) {
        return "user:" + userId;
    }

    public static String revisionKey(String scopeKey) {
        return PREFIX + "rev:" + scopeKey;
    }

    public static String stamp(long global, long tenant, long user) {
        return "g" + global + ".t" + tenant + ".u" + user;
    }

    /** Shared (L2) cache entry for one user / requested hospital at one policy stamp. */
    public static String accessKey(UUID userId, UUID requestedHospitalId, String stamp) {
        return PREFIX + "eff:" + userId + ":" + (requestedHospitalId == null ? "-" : requestedHospitalId) + ":" + stamp;
    }
}

package com.tattvamedha.moms.common.authz;

import java.util.UUID;

/** Computes (or fetches) the effective access of a user for a requested hospital. */
@FunctionalInterface
public interface EffectiveAccessLoader {

    /**
     * @param userId              the signed-in user
     * @param requestedHospitalId the hospital named by the request, or null for the user's default context
     */
    EffectiveAccess load(UUID userId, UUID requestedHospitalId);
}

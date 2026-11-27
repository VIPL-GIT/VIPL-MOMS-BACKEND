package com.tattvamedha.moms.consumer.history;

import com.tattvamedha.moms.common.authz.EffectiveAccess;
import com.tattvamedha.moms.common.authz.EffectiveAccessCache;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Whether a signed-in staff member may see a patient's records held by another hospital of the organisation.
 * The rule is the same as for the patient's own hospital: the person must hold the permission <em>in that
 * hospital</em> (an active assignment there and the permission in that hospital's effective set). Holding it in
 * one hospital never opens another. A set that could not be confirmed (stale cache during an outage) is refused.
 */
@Component
public class CrossHospitalAccess {

    private final EffectiveAccessCache cache;

    public CrossHospitalAccess(ObjectProvider<EffectiveAccessCache> cache) {
        this.cache = cache.getIfAvailable();
    }

    public boolean allowed(UUID userId, UUID hospitalId, String permission) {
        if (cache == null || userId == null || hospitalId == null) {
            return false; // token-only mode (tests): no other hospital's permissions are known
        }
        EffectiveAccessCache.Lookup lookup = cache.lookup(userId, hospitalId);
        EffectiveAccess a = lookup.access();
        return !lookup.stale() && a != null && a.active() && a.hospitalAuthorized() && hospitalId.equals(a.hospitalId())
                && a.has(permission);
    }
}

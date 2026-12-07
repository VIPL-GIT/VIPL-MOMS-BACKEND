package com.tattvamedha.moms.common.entitlement;

import java.util.UUID;

/** Redis keys shared by tenant-service (writer) and every service (readers). */
public final class EntitlementKeys {
    private EntitlementKeys() {
    }

    public static final String HEADER_STATUS = "X-Subscription-Status";
    public static final String HEADER_ENDS_ON = "X-Subscription-Ends-On";

    /** Bumped by tenant-service whenever an organisation's subscription, licences or features change. */
    public static String revision(UUID tenantId) {
        return "moms:entitlement:rev:" + tenantId;
    }
}

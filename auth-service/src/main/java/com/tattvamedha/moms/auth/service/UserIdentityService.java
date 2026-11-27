package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;

public interface UserIdentityService {
    ResolvedUserIdentity resolve(String identifier);
    UserAccount findByIdentifier(String identifier);
    void ensureIdentifierVerified(ResolvedUserIdentity identity);
    DeliveryChannel resolveOtpChannel(
            ResolvedUserIdentity identity,
            DeliveryChannel requestedChannel,
            boolean allowUnverifiedStaffActivation);
    String destination(UserAccount user, DeliveryChannel channel);
    void ensureActiveLoginAllowed(UserAccount user);
    void ensureOtpLoginAllowed(UserAccount user);

    /**
     * Forgot-password is allowed for active accounts and for accounts temporarily locked
     * by failed sign-ins (proving control of a verified contact clears the lock). Blocked,
     * suspended, archived and not-yet-activated accounts are refused.
     */
    void ensurePasswordRecoveryAllowed(UserAccount user);
}

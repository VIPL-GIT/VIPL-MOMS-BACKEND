package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.service.FirstLoginSecurityPolicyService;
import org.springframework.stereotype.Service;

/**
 * Default MOMS first-login policy.
 *
 * <p>Platform administrators and staff accounts are privileged identities and
 * must verify an OTP and choose a password before their first session.
 * Healthcare consumers use the consumer registration flow and are never sent
 * through staff first-login setup merely because an old row still carries
 * firstLoginSetupRequired=true.</p>
 *
 * <p>Staff policy can later be refined by hospital/role policy without
 * duplicating this decision in React or Flutter.</p>
 */
@Service
public class FirstLoginSecurityPolicyServiceImpl
        implements FirstLoginSecurityPolicyService {

    @Override
    public boolean requiresPrivilegedSecureSetup(UserAccount user) {
        if (user == null || !user.isFirstLoginSetupRequired()) {
            return false;
        }
        return user.getUserType() == UserType.PLATFORM_ADMIN
                || user.getUserType() == UserType.STAFF;
    }
}

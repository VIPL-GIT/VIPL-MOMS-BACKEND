package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.UserAccount;

/**
 * Central policy deciding whether an account must complete the staff
 * first-login flow (verify an OTP, then choose a password).
 *
 * <p>Healthcare consumers are intentionally excluded: their registration
 * flow already sets the initial password.</p>
 */
public interface FirstLoginSecurityPolicyService {
    boolean requiresPrivilegedSecureSetup(UserAccount user);
}

package com.tattvamedha.moms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.service.impl.FirstLoginSecurityPolicyServiceImpl;
import org.junit.jupiter.api.Test;

class FirstLoginSecurityPolicyServiceImplTest {
    private final FirstLoginSecurityPolicyServiceImpl policy =
            new FirstLoginSecurityPolicyServiceImpl();

    @Test
    void requiresSecureSetupForPlatformAdminAndStaffWhenFlagged() {
        UserAccount platformAdmin = user(UserType.PLATFORM_ADMIN, true);
        UserAccount staff = user(UserType.STAFF, true);

        assertThat(policy.requiresPrivilegedSecureSetup(platformAdmin)).isTrue();
        assertThat(policy.requiresPrivilegedSecureSetup(staff)).isTrue();
    }

    @Test
    void neverRoutesHealthcareConsumerIntoStaffFirstLoginSetup() {
        UserAccount consumer = user(UserType.HEALTHCARE_USER_CONSUMER, true);

        assertThat(policy.requiresPrivilegedSecureSetup(consumer)).isFalse();
    }

    @Test
    void doesNotRequireSetupWhenFirstLoginFlagIsClear() {
        assertThat(policy.requiresPrivilegedSecureSetup(
                user(UserType.PLATFORM_ADMIN, false))).isFalse();
    }

    private UserAccount user(UserType type, boolean firstLoginRequired) {
        UserAccount user = new UserAccount();
        user.setUserType(type);
        user.setFirstLoginSetupRequired(firstLoginRequired);
        return user;
    }
}

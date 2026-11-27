package com.tattvamedha.moms.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.AuthServiceException;
import com.tattvamedha.moms.auth.security.SignInChannelPolicy.Channel;
import org.junit.jupiter.api.Test;

class SignInChannelPolicyTest {

    private final SignInChannelPolicy policy = new SignInChannelPolicy();

    @Test
    void applicationNamesMapToChannels() {
        assertThat(SignInChannelPolicy.channelOf("MOMS Web Portal")).isEqualTo(Channel.WEB_PORTAL);
        assertThat(SignInChannelPolicy.channelOf(" moms staff ")).isEqualTo(Channel.STAFF_APP);
        assertThat(SignInChannelPolicy.channelOf("Swastya")).isEqualTo(Channel.PATIENT_APP);
        assertThat(SignInChannelPolicy.channelOf(null)).isEqualTo(Channel.UNSPECIFIED);
        assertThat(SignInChannelPolicy.channelOf("curl")).isEqualTo(Channel.UNSPECIFIED);
    }

    @Test
    void patientsUseOnlyThePatientApp() {
        UserAccount patient = user(UserType.HEALTHCARE_USER_CONSUMER, true, true);
        assertThatCode(() -> policy.check(patient, Channel.PATIENT_APP)).doesNotThrowAnyException();
        assertRefused(patient, Channel.WEB_PORTAL);
        assertRefused(patient, Channel.STAFF_APP);
    }

    @Test
    void staffFollowTheirAccessSwitches() {
        assertThatCode(() -> policy.check(user(UserType.STAFF, true, true), Channel.WEB_PORTAL)).doesNotThrowAnyException();
        assertRefused(user(UserType.STAFF, false, true), Channel.WEB_PORTAL);
        assertThatCode(() -> policy.check(user(UserType.STAFF, false, true), Channel.STAFF_APP)).doesNotThrowAnyException();
        assertRefused(user(UserType.STAFF, true, false), Channel.STAFF_APP);
        assertRefused(user(UserType.STAFF, true, true), Channel.PATIENT_APP);
    }

    @Test
    void platformAdministratorsUseThePortal() {
        UserAccount admin = user(UserType.PLATFORM_ADMIN, false, false);
        assertThatCode(() -> policy.check(admin, Channel.WEB_PORTAL)).doesNotThrowAnyException();
        assertRefused(admin, Channel.STAFF_APP);
    }

    @Test
    void callsWithoutAnApplicationNameAreNotChannelChecked() {
        assertThatCode(() -> policy.check(user(UserType.STAFF, false, false), Channel.UNSPECIFIED)).doesNotThrowAnyException();
    }

    private void assertRefused(UserAccount user, Channel channel) {
        assertThatThrownBy(() -> policy.check(user, channel))
                .isInstanceOf(AuthServiceException.class)
                .extracting(e -> ((AuthServiceException) e).getCode()).isEqualTo("SIGN_IN_CHANNEL_NOT_ALLOWED");
    }

    private static UserAccount user(UserType type, boolean web, boolean mobile) {
        UserAccount u = new UserAccount();
        u.setUserType(type);
        u.setWebAccessEnabled(web);
        u.setMobileAccessEnabled(mobile);
        return u;
    }
}

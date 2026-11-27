package com.tattvamedha.moms.auth.integration.notification;

import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OtpPurposeContractTest {

    @Test
    void containsAllNotificationBackedOtpPurposes() {
        assertThat(OtpPurpose.values()).contains(
                OtpPurpose.HEALTHCARE_CONSUMER_REGISTRATION,
                OtpPurpose.LOGIN,
                OtpPurpose.FIRST_LOGIN_SETUP,
                OtpPurpose.PASSWORD_RESET,
                OtpPurpose.STAFF_ACTIVATION,
                OtpPurpose.EMAIL_VERIFICATION,
                OtpPurpose.MOBILE_VERIFICATION,
                OtpPurpose.CONTACT_CHANGE_OLD,
                OtpPurpose.CONTACT_CHANGE_NEW);
    }
}

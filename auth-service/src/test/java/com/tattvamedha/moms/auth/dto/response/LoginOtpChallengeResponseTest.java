package com.tattvamedha.moms.auth.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LoginOtpChallengeResponseTest {
    @Test
    void exposesBackendDeterminedFirstLoginInstructions() {
        LoginOtpChallengeResponse response = new LoginOtpChallengeResponse(
                UUID.randomUUID(),
                Instant.now().plusSeconds(300),
                "ba***@gmail.com",
                DeliveryChannel.EMAIL,
                OtpPurpose.FIRST_LOGIN_SETUP,
                true,
                "VERIFY_OTP_THEN_COMPLETE_FIRST_LOGIN_SETUP",
                "/api/v1/auth/first-login/passkey/setup");

        assertThat(response.firstLoginSetupRequired()).isTrue();
        assertThat(response.otpPurpose()).isEqualTo(OtpPurpose.FIRST_LOGIN_SETUP);
        assertThat(response.setupEndpoint()).isEqualTo("/api/v1/auth/first-login/passkey/setup");
    }
}

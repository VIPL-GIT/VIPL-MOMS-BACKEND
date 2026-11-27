package com.tattvamedha.moms.auth.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class FirstLoginSetupRequiredExceptionTest {
    @Test
    void providesMachineReadableNextStep() {
        FirstLoginSetupRequiredException exception = new FirstLoginSetupRequiredException();

        assertThat(exception.getCode()).isEqualTo("FIRST_LOGIN_SETUP_REQUIRED");
        assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exception.getProperties())
                .containsEntry("firstLoginSetupRequired", true)
                .containsEntry("nextStep", "REQUEST_FIRST_LOGIN_OTP")
                .containsEntry("setupEndpoint", "/api/v1/auth/first-login/setup");
    }
}

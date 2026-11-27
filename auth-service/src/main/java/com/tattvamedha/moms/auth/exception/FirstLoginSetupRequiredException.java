package com.tattvamedha.moms.auth.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;

/** Raised when password or other active-account login is attempted before first-login setup. */
public class FirstLoginSetupRequiredException extends AuthServiceException {
    public FirstLoginSetupRequiredException() {
        super(
                "FIRST_LOGIN_SETUP_REQUIRED",
                HttpStatus.CONFLICT,
                "First-login setup is required. Request and verify an OTP, then set your password.",
                Map.of(
                        "firstLoginSetupRequired", true,
                        "nextStep", "REQUEST_FIRST_LOGIN_OTP",
                        "otpRequestEndpoint", "/api/v1/auth/otp/request",
                        "otpVerifyEndpoint", "/api/v1/auth/otp/verify",
                        "setupEndpoint", "/api/v1/auth/first-login/setup"));
    }
}

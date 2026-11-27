package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class OtpValidationException extends AuthServiceException {
    public OtpValidationException(String message) {
        super("OTP_VALIDATION_FAILED", HttpStatus.UNAUTHORIZED, message);
    }
}

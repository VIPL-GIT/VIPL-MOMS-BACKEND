package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

/** Raised when Notification Service cannot accept an OTP delivery request. */
public class OtpDeliveryException extends AuthServiceException {
    public OtpDeliveryException(String message) {
        super("OTP_DELIVERY_FAILED", HttpStatus.BAD_GATEWAY, message);
    }
}

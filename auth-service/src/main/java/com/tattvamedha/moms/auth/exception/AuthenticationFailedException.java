package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class AuthenticationFailedException extends AuthServiceException {
    public AuthenticationFailedException(String message) {
        super("AUTHENTICATION_FAILED", HttpStatus.UNAUTHORIZED, message);
    }
}

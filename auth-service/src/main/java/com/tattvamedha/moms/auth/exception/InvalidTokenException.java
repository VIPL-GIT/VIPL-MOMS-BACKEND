package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class InvalidTokenException extends AuthServiceException {
    public InvalidTokenException(String message) {
        super("INVALID_TOKEN", HttpStatus.UNAUTHORIZED, message);
    }
}

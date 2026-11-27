package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class InvalidRequestException extends AuthServiceException {
    public InvalidRequestException(String message) {
        super("INVALID_REQUEST", HttpStatus.BAD_REQUEST, message);
    }
}

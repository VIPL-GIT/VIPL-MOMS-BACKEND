package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class ConflictException extends AuthServiceException {
    public ConflictException(String message) {
        super("RESOURCE_CONFLICT", HttpStatus.CONFLICT, message);
    }
}

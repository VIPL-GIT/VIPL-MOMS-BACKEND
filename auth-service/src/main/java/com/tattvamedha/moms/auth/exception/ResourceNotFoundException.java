package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends AuthServiceException {
    public ResourceNotFoundException(String message) {
        super("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, message);
    }
}

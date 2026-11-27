package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class SecurityConfigurationException extends AuthServiceException {
    public SecurityConfigurationException(String message) {
        super("SECURITY_CONFIGURATION_ERROR", HttpStatus.INTERNAL_SERVER_ERROR, message);
    }
}

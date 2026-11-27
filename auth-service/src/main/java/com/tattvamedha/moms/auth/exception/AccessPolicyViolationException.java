package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class AccessPolicyViolationException extends AuthServiceException {
    public AccessPolicyViolationException(String message) {
        super("ACCESS_POLICY_VIOLATION", HttpStatus.FORBIDDEN, message);
    }
}

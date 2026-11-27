package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

public class RateLimitExceededException extends AuthServiceException {
    public RateLimitExceededException(String message) {
        super("RATE_LIMIT_EXCEEDED", HttpStatus.TOO_MANY_REQUESTS, message);
    }
}

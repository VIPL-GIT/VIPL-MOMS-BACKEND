package com.tattvamedha.moms.common.authz;

/** Raised when effective permissions cannot be resolved (auth-service unreachable and nothing cached). */
public class AuthzUnavailableException extends RuntimeException {
    public AuthzUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

/** The action needs the password to have been entered recently; the client asks for it and retries. */
public class RecentAuthenticationRequiredException extends AuthServiceException {
    public RecentAuthenticationRequiredException() {
        super("RECENT_AUTHENTICATION_REQUIRED", HttpStatus.BAD_REQUEST,
                "For your security, please confirm your password to continue.");
    }
}

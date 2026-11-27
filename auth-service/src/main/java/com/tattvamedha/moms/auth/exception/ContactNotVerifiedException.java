package com.tattvamedha.moms.auth.exception;

import org.springframework.http.HttpStatus;

/** Raised when an unverified email or mobile number is used for authentication. */
public class ContactNotVerifiedException extends AuthServiceException {
    public ContactNotVerifiedException(String message) {
        super("CONTACT_NOT_VERIFIED", HttpStatus.CONFLICT, message);
    }
}

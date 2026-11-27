package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** Holder for small exception helpers; the concrete exception types live in this package. */
public final class Exceptions {
    private Exceptions() {
    }

    /** "Patient record was not found." */
    public static ResourceNotFoundException notFound(String resourceLabel) {
        return new ResourceNotFoundException(resourceLabel);
    }

    public static MomsException of(HttpStatus status, String code, String message) {
        return new MomsException(status, code, message);
    }
}

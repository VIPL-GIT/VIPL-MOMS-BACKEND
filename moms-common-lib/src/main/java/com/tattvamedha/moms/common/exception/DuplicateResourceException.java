package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** A record with the same business identity already exists. */
public class DuplicateResourceException extends MomsException {

    public DuplicateResourceException(String message) {
        super(HttpStatus.CONFLICT, "DUPLICATE_RECORD", message);
    }

    public DuplicateResourceException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}

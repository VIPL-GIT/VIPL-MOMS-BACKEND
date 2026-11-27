package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** A record cannot be deleted or changed because other records still depend on it (HTTP 409). */
public class ResourceInUseException extends MomsException {

    public ResourceInUseException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}

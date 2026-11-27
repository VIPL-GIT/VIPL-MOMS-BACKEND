package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** Requested record does not exist or is outside the caller's scope (deliberately indistinguishable to prevent IDOR probing). */
public class ResourceNotFoundException extends MomsException {

    public ResourceNotFoundException(String resourceLabel) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", resourceLabel + " record was not found.");
    }

    public ResourceNotFoundException(String code, String message) {
        super(HttpStatus.NOT_FOUND, code, message);
    }
}

package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** A resource (slot, bed, stock, doctor) is not available for the requested operation. */
public class ResourceUnavailableException extends MomsException {

    public ResourceUnavailableException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}

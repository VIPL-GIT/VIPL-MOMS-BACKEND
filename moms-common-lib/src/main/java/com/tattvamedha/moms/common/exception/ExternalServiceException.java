package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/** A dependent service or provider could not be reached; the operation was not completed. */
public class ExternalServiceException extends MomsException {

    public ExternalServiceException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "EXTERNAL_SERVICE_UNAVAILABLE", message);
    }

    public ExternalServiceException(String code, String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message);
    }
}

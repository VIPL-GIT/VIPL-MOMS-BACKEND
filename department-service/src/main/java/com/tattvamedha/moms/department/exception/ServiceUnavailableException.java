package com.tattvamedha.moms.department.exception;

/** A required downstream service could not confirm the operation (HTTP 503). */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}

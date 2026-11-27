package com.tattvamedha.moms.administration.exception;

/** A service this request depends on could not answer (HTTP 503). The caller may retry. */
public class ServiceUnavailableException extends RuntimeException {
    public ServiceUnavailableException(String message) {
        super(message);
    }
}

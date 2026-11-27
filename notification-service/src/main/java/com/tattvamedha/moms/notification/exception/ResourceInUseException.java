package com.tattvamedha.moms.notification.exception;

/** The record is still used by other records and cannot be deleted or changed this way (HTTP 409). */
public class ResourceInUseException extends RuntimeException {

    private final String code;

    public ResourceInUseException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

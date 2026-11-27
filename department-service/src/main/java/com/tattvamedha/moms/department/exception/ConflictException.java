package com.tattvamedha.moms.department.exception;

/** A business conflict (HTTP 409) with a stable code the frontend can rely on. */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String message) {
        this("CONFLICT", message);
    }

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

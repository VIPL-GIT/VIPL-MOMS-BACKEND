package com.tattvamedha.moms.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base type for all expected, user-facing business failures. The message must be safe to show to a hospital user.
 */
public class MomsException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public MomsException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    private java.util.List<com.tattvamedha.moms.common.api.ApiResponse.FieldViolation> errors;

    /** Field-level messages shown next to the inputs (field → message). */
    public MomsException withErrors(java.util.Map<String, String> fieldMessages) {
        this.errors = fieldMessages == null ? null : fieldMessages.entrySet().stream()
                .map(e -> new com.tattvamedha.moms.common.api.ApiResponse.FieldViolation(e.getKey(), e.getValue()))
                .toList();
        return this;
    }

    public java.util.List<com.tattvamedha.moms.common.api.ApiResponse.FieldViolation> getErrors() {
        return errors;
    }
}

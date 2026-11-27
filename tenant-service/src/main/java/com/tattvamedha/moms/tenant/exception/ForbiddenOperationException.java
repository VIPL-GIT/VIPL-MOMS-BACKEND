package com.tattvamedha.moms.tenant.exception;
public class ForbiddenOperationException extends RuntimeException {
    public ForbiddenOperationException(String message) { super(message); }
}

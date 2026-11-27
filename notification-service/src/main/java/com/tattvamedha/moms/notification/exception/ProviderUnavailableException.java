package com.tattvamedha.moms.notification.exception;

public class ProviderUnavailableException extends RuntimeException {
    private final String code;
    public ProviderUnavailableException(String code, String message) {
        super(message);
        this.code = code;
    }
    public ProviderUnavailableException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }
    public String getCode() { return code; }
}

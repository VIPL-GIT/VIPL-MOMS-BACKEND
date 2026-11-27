package com.tattvamedha.moms.notification.exception;

public class NotificationValidationException extends RuntimeException {
    private final String code;
    public NotificationValidationException(String code, String message) {
        super(message);
        this.code = code;
    }
    public String getCode() { return code; }
}

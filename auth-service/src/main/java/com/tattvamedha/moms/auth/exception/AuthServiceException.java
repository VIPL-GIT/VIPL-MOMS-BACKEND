package com.tattvamedha.moms.auth.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;

/** Base typed exception for predictable Auth Service failures. */
public class AuthServiceException extends RuntimeException {
    private final String code;
    private final HttpStatus status;
    private final Map<String, Object> properties;

    public AuthServiceException(String code, HttpStatus status, String message) {
        this(code, status, message, Map.of());
    }

    public AuthServiceException(
            String code,
            HttpStatus status,
            String message,
            Map<String, Object> properties) {
        super(message);
        this.code = code;
        this.status = status;
        this.properties = properties == null ? Map.of() : Map.copyOf(properties);
    }

    public String getCode() { return code; }
    public HttpStatus getStatus() { return status; }
    public Map<String, Object> getProperties() { return properties; }
}

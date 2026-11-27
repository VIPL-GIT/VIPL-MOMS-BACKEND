package com.tattvamedha.moms.auth.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;

/** Predictable validation failure raised before staff Auth data is mutated. */
public class StaffProvisioningValidationException extends AuthServiceException {
    public StaffProvisioningValidationException(
            String code,
            String message,
            String field) {
        super(
                code,
                HttpStatus.BAD_REQUEST,
                message,
                field == null ? Map.of() : Map.of("field", field));
    }
}

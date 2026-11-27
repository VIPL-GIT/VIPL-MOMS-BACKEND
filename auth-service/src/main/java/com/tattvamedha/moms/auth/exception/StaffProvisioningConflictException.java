package com.tattvamedha.moms.auth.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;

/** Predictable identity/contact conflict raised by staff provisioning preflight. */
public class StaffProvisioningConflictException extends AuthServiceException {
    public StaffProvisioningConflictException(
            String code,
            String message,
            String field) {
        super(
                code,
                HttpStatus.CONFLICT,
                message,
                field == null ? Map.of() : Map.of("field", field));
    }
}

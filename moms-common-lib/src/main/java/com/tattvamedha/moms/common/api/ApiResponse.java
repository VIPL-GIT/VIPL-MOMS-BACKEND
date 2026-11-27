package com.tattvamedha.moms.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tattvamedha.moms.common.web.TraceContext;
import java.time.Instant;
import java.util.List;

/**
 * The single response envelope used by every MOMS business service.
 *
 * <pre>
 * { "success": true, "status": 201, "code": "PATIENT_CREATED", "message": "...",
 *   "data": {...}, "errors": [...], "timestamp": "...", "traceId": "..." }
 * </pre>
 *
 * @param <T> payload type
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        int status,
        String code,
        String message,
        T data,
        List<FieldViolation> errors,
        Instant timestamp,
        String traceId) {

    public static <T> ApiResponse<T> ok(String code, String message, T data) {
        return new ApiResponse<>(true, 200, code, message, data, null, Instant.now(), TraceContext.currentTraceId());
    }

    public static <T> ApiResponse<T> ok(T data) {
        return ok("OK", "Request completed successfully", data);
    }

    public static <T> ApiResponse<T> created(String code, String message, T data) {
        return new ApiResponse<>(true, 201, code, message, data, null, Instant.now(), TraceContext.currentTraceId());
    }

    public static ApiResponse<Void> error(int status, String code, String message, List<FieldViolation> errors) {
        return new ApiResponse<>(false, status, code, message, null,
                errors == null || errors.isEmpty() ? null : errors, Instant.now(), TraceContext.currentTraceId());
    }

    /** A single field-level validation problem. */
    public record FieldViolation(String field, String message) {
    }
}

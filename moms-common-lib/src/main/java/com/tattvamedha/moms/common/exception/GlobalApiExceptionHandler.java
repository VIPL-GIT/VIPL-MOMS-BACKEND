package com.tattvamedha.moms.common.exception;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.ApiResponse.FieldViolation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Converts every failure into the standard {@link ApiResponse} envelope. Never leaks SQL, stack traces or class
 * names; unexpected failures return a generic message with the trace ID so support can find the log entry.
 */
@RestControllerAdvice
public class GlobalApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalApiExceptionHandler.class);

    private final ConstraintMessageCatalog constraints;

    public GlobalApiExceptionHandler(ConstraintMessageCatalog constraints) {
        this.constraints = constraints;
    }

    @ExceptionHandler(MomsException.class)
    ResponseEntity<ApiResponse<Void>> business(MomsException ex, HttpServletRequest request) {
        if (ex.getStatus().is5xxServerError()) {
            log.error("Business operation failed code={} path={} message={}", ex.getCode(), request.getRequestURI(), ex.getMessage());
        } else {
            log.warn("Business rule rejected request code={} path={} status={}", ex.getCode(), request.getRequestURI(), ex.getStatus().value());
        }
        return respond(ex.getStatus(), ex.getCode(), ex.getMessage(), ex.getErrors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> invalidBody(MethodArgumentNotValidException ex) {
        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldViolation(e.getField(), e.getDefaultMessage()))
                .toList();
        List<FieldViolation> global = ex.getBindingResult().getGlobalErrors().stream()
                .map(e -> new FieldViolation(e.getObjectName(), e.getDefaultMessage()))
                .toList();
        var all = new java.util.ArrayList<>(errors);
        all.addAll(global);
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please complete the highlighted fields.", all);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiResponse<Void>> invalidParameters(HandlerMethodValidationException ex) {
        List<FieldViolation> errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> new FieldViolation(r.getMethodParameter().getParameterName(), e.getDefaultMessage())))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please complete the highlighted fields.", errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiResponse<Void>> constraintViolation(ConstraintViolationException ex) {
        List<FieldViolation> errors = ex.getConstraintViolations().stream()
                .map(v -> new FieldViolation(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please complete the highlighted fields.", errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Void>> unreadable(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getMostSpecificCause();
        // Type and JSON location only: Jackson messages can echo submitted values (patient data).
        String location = cause instanceof tools.jackson.core.JacksonException je ? je.getPathReference() : "n/a";
        log.warn("Unreadable request body cause={} path={}", cause.getClass().getSimpleName(), location);
        return respond(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "The submitted details could not be read. Please check them and try again.", null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiResponse<Void>> typeMismatch(MethodArgumentTypeMismatchException ex) {
        return respond(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "One of the values in this request is not valid.",
                List.of(new FieldViolation(ex.getName(), "Invalid value")));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class})
    ResponseEntity<ApiResponse<Void>> missingParam(MissingServletRequestParameterException ex) {
        return respond(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER", "Some required information is missing.",
                List.of(new FieldViolation(ex.getParameterName(), "Required")));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiResponse<Void>> missingHeader(MissingRequestHeaderException ex) {
        if (ex.getHeaderName().toLowerCase().contains("hospital")) {
            return respond(HttpStatus.BAD_REQUEST, "HOSPITAL_CONTEXT_REQUIRED", "Please select a hospital first.", null);
        }
        if ("idempotency-key".equalsIgnoreCase(ex.getHeaderName())) {
            return respond(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED", "Please reload the page and try again.", null);
        }
        return respond(HttpStatus.BAD_REQUEST, "MISSING_HEADER", "The request is incomplete. Please reload the page and try again.", null);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiResponse<Void>> optimisticLock(ObjectOptimisticLockingFailureException ex) {
        log.warn("Concurrent modification detected entity={}", ex.getPersistentClassName());
        return respond(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                "This record was changed by another user. Please reload and try again.", null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException ex) {
        String detail = ex.getMostSpecificCause().getMessage();
        var known = constraints.resolve(detail);
        if (known.isPresent()) {
            log.warn("Data constraint rejected request code={}", known.get().code());
            return respond(HttpStatus.CONFLICT, known.get().code(), known.get().text(), null);
        }
        // Constraint name only, never values: values may contain patient data.
        log.warn("Unmapped data integrity violation: {}", constraintNameOnly(detail));
        return respond(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "The request conflicts with existing data. Please verify the values and try again.", null);
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    ResponseEntity<ApiResponse<Void>> accessDenied(RuntimeException ex, HttpServletRequest request) {
        if (com.tattvamedha.moms.common.authz.AuthzContext.unavailable(request)) {
            return respond(HttpStatus.SERVICE_UNAVAILABLE, "AUTHZ_UNAVAILABLE",
                    "Access checks are temporarily unavailable. Please try again shortly.", null);
        }
        var actor = com.tattvamedha.moms.common.security.ActorResolver.currentOptional();
        log.warn("Access denied path={} method={} userId={}", request.getRequestURI(), request.getMethod(),
                actor.map(a -> a.userId()).orElse(null));
        if (com.tattvamedha.moms.common.authz.AuthzContext.clientStampOutdated(request)) {
            return respond(HttpStatus.FORBIDDEN, "ACCESS_CHANGED",
                    "Your access permissions have changed. Please refresh this page.", null);
        }
        return respond(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You don't have permission to perform this action.", null);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiResponse<Void>> unauthenticated(AuthenticationException ex) {
        return respond(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Your session has expired. Please sign in again.", null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiResponse<Void>> noRoute(NoResourceFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, "ENDPOINT_NOT_FOUND", "The requested page or action does not exist.", null);
    }

    /**
     * An upload over the server's fixed ceiling (spring.servlet.multipart.max-file-size). Tomcat reports it either
     * directly or wrapped in a general multipart error; both are a plain 413 for the person, never a 500.
     */
    @ExceptionHandler({org.springframework.web.multipart.MaxUploadSizeExceededException.class,
            org.springframework.web.multipart.MultipartException.class})
    ResponseEntity<ApiResponse<Void>> uploadRejected(Exception ex, HttpServletRequest request) {
        if (ex instanceof org.springframework.web.multipart.MaxUploadSizeExceededException || sizeLimit(ex)) {
            log.warn("Upload over the server ceiling path={}", request.getRequestURI());
            return respond(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "This file exceeds the allowed upload size.", null);
        }
        log.warn("Unreadable upload path={} cause={}", request.getRequestURI(), ex.getClass().getSimpleName());
        return respond(HttpStatus.BAD_REQUEST, "UPLOAD_UNREADABLE", "This file could not be uploaded. Please try again.", null);
    }

    private static boolean sizeLimit(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String name = t.getClass().getSimpleName();
            if (name.contains("SizeLimitExceeded") || name.contains("SizeException") || name.contains("MaxUploadSize")) {
                return true;
            }
            if (t.getCause() == t) break;
        }
        return false;
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiResponse<Void>> methodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "This operation is not supported on this endpoint.", null);
    }

    /**
     * The database is saturated (no free connection within the pool timeout) or a query ran past the transaction
     * timeout. This is load, not a bug: answer 503 with a retry hint instead of a 500 (measured under load,
     * docs/PERFORMANCE.md). The exception text (pool sizes, SQL) is logged, never returned.
     */
    @ExceptionHandler({org.springframework.transaction.CannotCreateTransactionException.class,
            org.springframework.transaction.TransactionTimedOutException.class,
            org.springframework.dao.QueryTimeoutException.class,
            org.springframework.dao.TransientDataAccessResourceException.class,
            org.hibernate.exception.JDBCConnectionException.class,
            java.sql.SQLTransientConnectionException.class})
    ResponseEntity<ApiResponse<Void>> busy(Exception ex, HttpServletRequest request) {
        log.warn("Database busy path={} cause={}", request.getRequestURI(), ex.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "5")
                .body(respond(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_BUSY",
                        "The system is busy right now. Please try again in a few seconds.", null).getBody());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> unexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled failure path={}", request.getRequestURI(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "We couldn't complete your request. Please try again.", null);
    }

    private static String constraintNameOnly(String detail) {
        if (detail == null) {
            return "unknown";
        }
        int idx = detail.indexOf("constraint \"");
        if (idx < 0) {
            return "unnamed";
        }
        int end = detail.indexOf('"', idx + 12);
        return end > idx ? detail.substring(idx + 12, end) : "unnamed";
    }

    private static ResponseEntity<ApiResponse<Void>> respond(HttpStatus status, String code, String message,
                                                             List<FieldViolation> errors) {
        return ResponseEntity.status(status).body(ApiResponse.error(status.value(), code, message, errors));
    }
}

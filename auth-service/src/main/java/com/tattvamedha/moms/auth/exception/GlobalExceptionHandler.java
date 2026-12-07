package com.tattvamedha.moms.auth.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Converts controller and service exceptions into RFC Problem Details. */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AuthServiceException.class)
    public ResponseEntity<ProblemDetail> handleAuthException(
            AuthServiceException ex, HttpServletRequest request) {
        log.warn("Auth request rejected code={} path={} message={}",
                ex.getCode(), request.getRequestURI(), ex.getMessage());
        return response(ex.getStatus(), ex.getCode(), ex.getMessage(), request, null, ex.getProperties());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return response(HttpStatus.BAD_REQUEST, "REQUEST_VALIDATION_FAILED",
                "Request validation failed", request, errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraint(
            ConstraintViolationException ex, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "CONSTRAINT_VIOLATION",
                ex.getMessage(), request, null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("Malformed request body path={}", request.getRequestURI());
        return response(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST_BODY",
                "Request body is missing, malformed, or contains an unsupported value", request, null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_PARAMETER",
                "Request parameter '" + ex.getName() + "' has an invalid value", request, null);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(
            MissingRequestHeaderException ex, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "MISSING_REQUEST_HEADER",
                "Required request header is missing: " + ex.getHeaderName(), request, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return response(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "HTTP method is not supported for this endpoint", request, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(
            NoResourceFoundException ex, HttpServletRequest request) {
        return response(HttpStatus.NOT_FOUND, "ENDPOINT_NOT_FOUND",
                "Requested endpoint does not exist", request, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaximumUploadSize(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return response(HttpStatus.PAYLOAD_TOO_LARGE, "PROFILE_IMAGE_TOO_LARGE",
                "The uploaded profile image exceeds the configured size limit",
                request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        DatabaseConflict conflict = classifyDatabaseConflict(ex);
        log.warn(
                "Database constraint violation code={} path={}",
                conflict.code(),
                request.getRequestURI());
        return response(
                HttpStatus.CONFLICT,
                conflict.code(),
                conflict.detail(),
                request,
                null);
    }

    private DatabaseConflict classifyDatabaseConflict(
            DataIntegrityViolationException ex) {
        StringBuilder details = new StringBuilder();
        Throwable current = ex;
        while (current != null) {
            if (current.getMessage() != null) {
                details.append(' ').append(current.getMessage().toLowerCase());
            }
            current = current.getCause();
        }
        String message = details.toString();

        if (message.contains("uk_staff_authority_user_code")) {
            return new DatabaseConflict(
                    "STAFF_AUTHORITY_CONFLICT",
                    "Staff permissions were changed concurrently. Retry the provisioning sync; duplicate permissions are not allowed.");
        }
        if (message.contains("ux_auth_user_staff_id")) {
            return new DatabaseConflict(
                    "STAFF_IDENTITY_ALREADY_PROVISIONED",
                    "This staff record is already linked to an authentication account. Refresh and synchronize the existing account.");
        }
        // V48: email and mobile are unique within patient accounts and within staff/administrator accounts.
        if (message.contains("ux_auth_user_email_patient")) {
            return new DatabaseConflict("PATIENT_EMAIL_ALREADY_IN_USE",
                    "A Swastya account already uses this email. Please sign in instead.");
        }
        if (message.contains("ux_auth_user_mobile_patient")) {
            return new DatabaseConflict("PATIENT_MOBILE_ALREADY_IN_USE",
                    "A Swastya account already uses this mobile number. Please sign in instead.");
        }
        if (message.contains("normalized_email")
                || message.contains("auth_user_accounts_normalized_email_key")) {
            return new DatabaseConflict(
                    "STAFF_EMAIL_ALREADY_IN_USE",
                    "Work email is already used by another staff or administrator account.");
        }
        if (message.contains("normalized_mobile")
                || message.contains("mobile_number")
                || message.contains("auth_user_accounts_normalized_mobile_key")) {
            return new DatabaseConflict(
                    "STAFF_MOBILE_ALREADY_IN_USE",
                    "Mobile number is already used by another staff or administrator account.");
        }
        if (message.contains("normalized_username")
                || message.contains("auth_user_accounts_username_key")) {
            return new DatabaseConflict(
                    "STAFF_USERNAME_CONFLICT",
                    "Staff authentication username already exists. Refresh and retry synchronization.");
        }
        if (message.contains("auth_roles_code_key")) {
            return new DatabaseConflict(
                    "STAFF_ROLE_CATALOG_CONFLICT",
                    "Auth role catalog changed concurrently. Refresh role configuration and retry.");
        }
        return new DatabaseConflict(
                "DATABASE_CONSTRAINT_VIOLATION",
                "The operation conflicts with existing data");
    }

    private record DatabaseConflict(String code, String detail) { }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        if (com.tattvamedha.moms.common.authz.AuthzContext.unavailable(request)) {
            return response(HttpStatus.SERVICE_UNAVAILABLE, "AUTHZ_UNAVAILABLE",
                    "Access checks are temporarily unavailable. Please try again shortly.", request, null);
        }
        log.warn("Access denied path={} method={}", request.getRequestURI(), request.getMethod());
        if (com.tattvamedha.moms.common.authz.AuthzContext.clientStampOutdated(request)) {
            return response(HttpStatus.FORBIDDEN, "ACCESS_CHANGED",
                    "Your access permissions have changed. Please refresh this page.", request, null);
        }
        return response(HttpStatus.FORBIDDEN, "ACCESS_DENIED",
                "You do not have permission to perform this operation", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(
            Exception ex, HttpServletRequest request) {
        var mistake = com.tattvamedha.moms.common.exception.ProblemResponses.forRequestMistake(ex, request);
        if (mistake.isPresent()) {
            return ResponseEntity.status(mistake.get().getStatus()).body(mistake.get());
        }
        log.error("Unhandled Auth Service error path={}", request.getRequestURI(), ex);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR",
                "We couldn't complete your request. Please try again.", request, null);
    }

    private ResponseEntity<ProblemDetail> response(
            HttpStatus status, String code, String detail,
            HttpServletRequest request, Object errors) {
        return response(status, code, detail, request, errors, Map.of());
    }

    private ResponseEntity<ProblemDetail> response(
            HttpStatus status, String code, String detail,
            HttpServletRequest request, Object errors,
            Map<String, Object> properties) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setType(URI.create("urn:moms:auth:error:" + code.toLowerCase()));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("correlationId", MDC.get("correlationId"));
        if (errors != null) {
            problem.setProperty("errors", errors);
        }
        if (properties != null) {
            properties.forEach(problem::setProperty);
        }
        return ResponseEntity.status(status).body(problem);
    }
}

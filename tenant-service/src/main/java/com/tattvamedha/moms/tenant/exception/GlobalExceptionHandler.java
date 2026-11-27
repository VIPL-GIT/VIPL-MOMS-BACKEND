package com.tattvamedha.moms.tenant.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.slf4j.*;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

/**
 * Error answers of tenant-service: problem details with a stable {@code code} and a user-safe message; request
 * mistakes are 4xx (Phase 11: they used to be 500), technical detail stays in the log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage(), request);
    }
    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.CONFLICT, "CONFLICT", ex.getMessage(), request);
    }
    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", ex.getMessage(), request);
    }
    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalid(InvalidRequestException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), request);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        ProblemDetail pd = com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                "Please complete the highlighted fields.", request);
        pd.setProperty("errors", com.tattvamedha.moms.common.exception.ProblemResponses.fieldErrors(ex.getBindingResult()));
        return pd;
    }
    /** Method-security denials (@PreAuthorize) are a 403, not an unexpected server error. */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ProblemDetail accessDenied(org.springframework.security.access.AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access refused path={}", request.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.accessDenied(request);
    }
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ProblemDetail integrity(org.springframework.dao.DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Tenant data conflict path={}", request.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "This conflicts with an existing record. Please check the details and try again.", request);
    }

    /** Errors from shared MOMS components (e.g. the file store refusing a file) keep their status, code and message. */
    @ExceptionHandler(com.tattvamedha.moms.common.exception.MomsException.class)
    ProblemDetail moms(com.tattvamedha.moms.common.exception.MomsException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(ex.getStatus(), ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.forRequestMistake(ex, request).orElseGet(() -> {
            log.error("Unhandled tenant request failure path={}", request.getRequestURI(), ex);
            return com.tattvamedha.moms.common.exception.ProblemResponses.problem(HttpStatus.INTERNAL_SERVER_ERROR, "UNEXPECTED_ERROR",
                    "We couldn't complete your request. Please try again.", request);
        });
    }
}

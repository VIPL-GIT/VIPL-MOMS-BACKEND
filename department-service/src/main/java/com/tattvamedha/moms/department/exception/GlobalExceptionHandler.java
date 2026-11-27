package com.tattvamedha.moms.department.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Every department-service error as a ProblemDetail that also carries {@code success:false}, a stable {@code code},
 * a user-facing {@code message} and the {@code correlationId}. Technical detail stays in the log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please correct the highlighted fields.", request);
        detail.setProperty("errors", ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage()))).toList());
        return detail;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("Unreadable department request path={} cause={}", request.getRequestURI(), ex.getMostSpecificCause().getClass().getSimpleName());
        return problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "The request is incomplete or contains an unsupported value.", request);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ProblemDetail badParameter(Exception ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "One of the request parameters is missing or invalid.", request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException ex, HttpServletRequest request) {
        log.warn("Department request rejected code={} path={}", ex.getCode(), request.getRequestURI());
        return problem(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex, HttpServletRequest request) {
        log.warn("Department request forbidden path={}", request.getRequestURI());
        return problem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalid(InvalidRequestException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), request);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    ProblemDetail unavailable(ServiceUnavailableException ex, HttpServletRequest request) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", ex.getMessage(), request);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail concurrent(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", "This department was changed by someone else. Reload it and try again.", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataConflict(DataIntegrityViolationException ex, HttpServletRequest request) {
        String cause = String.valueOf(ex.getMostSpecificCause().getMessage());
        boolean foreignKey = cause.contains("foreign key");
        log.warn("Department data conflict path={} kind={}", request.getRequestURI(), foreignKey ? "foreign-key" : "unique");
        return foreignKey
                ? problem(HttpStatus.CONFLICT, "RECORD_IN_USE", "This department is linked to other records and cannot be changed this way.", request)
                : problem(HttpStatus.CONFLICT, "DUPLICATE_RECORD", "A department record with these details already exists.", request);
    }

    /** Method-security denials (@PreAuthorize) are a 403, not an unexpected server error. */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ProblemDetail accessDenied(org.springframework.security.access.AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access refused path={}", request.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.accessDenied(request);
    }

    /** Errors from shared MOMS components (e.g. the file store refusing a file) keep their status, code and message. */
    @ExceptionHandler(com.tattvamedha.moms.common.exception.MomsException.class)
    ProblemDetail moms(com.tattvamedha.moms.common.exception.MomsException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(ex.getStatus(), ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex, HttpServletRequest request) {
        var mistake = com.tattvamedha.moms.common.exception.ProblemResponses.forRequestMistake(ex, request);
        if (mistake.isPresent()) {
            return mistake.get();
        }
        log.error("Unhandled department request failure path={}", request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "UNEXPECTED_ERROR",
                "Something went wrong. Please try again. If the issue continues, contact support with the reference ID.", request);
    }

    private ProblemDetail problem(HttpStatus status, String code, String message, HttpServletRequest request) {
        var detail = ProblemDetail.forStatusAndDetail(status, message);
        detail.setTitle(status.getReasonPhrase());
        detail.setProperty("success", false);
        detail.setProperty("code", code);
        detail.setProperty("message", message);
        detail.setProperty("correlationId", MDC.get("correlationId"));
        detail.setProperty("path", request.getRequestURI());
        detail.setProperty("timestamp", Instant.now());
        return detail;
    }
}

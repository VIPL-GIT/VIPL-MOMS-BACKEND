package com.tattvamedha.moms.administration.exception;

import com.tattvamedha.moms.common.exception.ProblemResponses;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Error answers of administration-service: RFC 7807 problem details with a stable {@code code}, a message that can
 * be shown to the user, field errors as {@code [{field, message}]} and the correlation ID. Request mistakes are 4xx
 * (Phase 11: they used to fall through to a 500), and technical detail stays in the log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException ex, HttpServletRequest r) {
        ProblemDetail d = ProblemResponses.problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please complete the highlighted fields.", r);
        d.setProperty("errors", ProblemResponses.fieldErrors(ex.getBindingResult()));
        return d;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest r) {
        return ProblemResponses.problem(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage(), r);
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException ex, HttpServletRequest r) {
        log.warn("Administration conflict path={} reason={}", r.getRequestURI(), ex.getMessage());
        return ProblemResponses.problem(HttpStatus.CONFLICT, "CONFLICT", ex.getMessage(), r);
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail bad(InvalidRequestException ex, HttpServletRequest r) {
        return ProblemResponses.problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), r);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    ProblemDetail unavailable(ServiceUnavailableException ex, HttpServletRequest r) {
        log.warn("Administration dependency unavailable path={} reason={}", r.getRequestURI(), ex.getMessage());
        return ProblemResponses.problem(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", ex.getMessage(), r);
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException ex, HttpServletRequest r) {
        return ProblemResponses.problem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", ex.getMessage(), r);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException ex, HttpServletRequest r) {
        log.warn("Administration data conflict path={}", r.getRequestURI());
        return ProblemResponses.problem(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "This conflicts with an existing record. Please check the details and try again.", r);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ProblemDetail accessDenied(org.springframework.security.access.AccessDeniedException ex, HttpServletRequest r) {
        log.warn("Access refused path={}", r.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.accessDenied(r);
    }

    @ExceptionHandler(com.tattvamedha.moms.common.exception.MomsException.class)
    ProblemDetail moms(com.tattvamedha.moms.common.exception.MomsException ex, HttpServletRequest r) {
        return ProblemResponses.problem(ex.getStatus(), ex.getCode(), ex.getMessage(), r);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex, HttpServletRequest r) {
        return ProblemResponses.forRequestMistake(ex, r).orElseGet(() -> {
            log.error("Unhandled administration request failure path={}", r.getRequestURI(), ex);
            return ProblemResponses.problem(HttpStatus.INTERNAL_SERVER_ERROR, "UNEXPECTED_ERROR",
                    "We couldn't complete your request. Please try again.", r);
        });
    }
}

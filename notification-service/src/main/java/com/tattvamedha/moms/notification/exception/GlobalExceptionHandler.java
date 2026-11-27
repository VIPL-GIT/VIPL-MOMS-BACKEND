package com.tattvamedha.moms.notification.exception;

import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), request, null);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    ProblemDetail duplicate(DuplicateResourceException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "DUPLICATE_RESOURCE", ex.getMessage(), request, null);
    }

    @ExceptionHandler(NotificationValidationException.class)
    ProblemDetail validation(NotificationValidationException ex, HttpServletRequest request) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, ex.getCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(WebhookAuthenticationException.class)
    ProblemDetail webhookAuthentication(WebhookAuthenticationException ex, HttpServletRequest request) {
        return problem(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_TOKEN", ex.getMessage(), request, null);
    }

    @ExceptionHandler(ProviderUnavailableException.class)
    ProblemDetail provider(ProviderUnavailableException ex, HttpServletRequest request) {
        log.warn("Notification provider failure code={} path={} message={}", ex.getCode(), request.getRequestURI(), ex.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, ex.getCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail beanValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return problem(HttpStatus.BAD_REQUEST, "REQUEST_VALIDATION_FAILED", "Please correct the highlighted fields.", request, errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingRequestHeaderException.class})
    ProblemDetail malformed(Exception ex, HttpServletRequest request) {
        // Parser messages can echo submitted values and class names: log the type only, show a plain message.
        log.warn("Malformed notification request path={} cause={}", request.getRequestURI(), ex.getClass().getSimpleName());
        return problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "The request is incomplete or contains an unsupported value.", request, null);
    }

    @ExceptionHandler(ResourceInUseException.class)
    ProblemDetail inUse(ResourceInUseException ex, HttpServletRequest request) {
        log.warn("Notification request blocked code={} path={}", ex.getCode(), request.getRequestURI());
        return problem(HttpStatus.CONFLICT, ex.getCode(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataConflict(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Database constraint violation path={}", request.getRequestURI(), ex);
        return problem(HttpStatus.CONFLICT, "DATABASE_CONSTRAINT_VIOLATION", "The request conflicts with existing notification data", request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail denied(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access refused path={}", request.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.accessDenied(request);
    }

    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail unauthenticated(AuthenticationException ex, HttpServletRequest request) {
        return problem(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "Authentication is required", request, null);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception ex, HttpServletRequest request) {
        var mistake = com.tattvamedha.moms.common.exception.ProblemResponses.forRequestMistake(ex, request);
        if (mistake.isPresent()) {
            return mistake.get();
        }
        log.error("Unhandled notification-service failure path={}", request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Something went wrong. Please try again. If the issue continues, contact support with the reference ID.", request, null);
    }

    private ProblemDetail problem(HttpStatus status, String code, String message,
                                  HttpServletRequest request, Object errors) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
        detail.setTitle(status.getReasonPhrase());
        detail.setType(URI.create("urn:moms:notification:error:" + code.toLowerCase().replace('_', '-')));
        detail.setProperty("code", code);
        detail.setProperty("path", request.getRequestURI());
        detail.setProperty("timestamp", Instant.now());
        detail.setProperty("correlationId", MDC.get("correlationId"));
        if (errors != null) detail.setProperty("errors", errors);
        return detail;
    }
}

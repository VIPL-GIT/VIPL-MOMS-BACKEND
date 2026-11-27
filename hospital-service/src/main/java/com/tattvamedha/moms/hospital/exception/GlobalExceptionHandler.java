package com.tattvamedha.moms.hospital.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException exception, HttpServletRequest request) {
        log.debug("Hospital resource not found path={}", request.getRequestURI());
        return detail(HttpStatus.NOT_FOUND, "NOT_FOUND", exception.getMessage(), request);
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail conflict(ConflictException exception, HttpServletRequest request) {
        log.warn("Hospital request rejected by business rule code={} path={}", exception.getCode(), request.getRequestURI());
        return detail(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    ProblemDetail unavailable(ServiceUnavailableException exception, HttpServletRequest request) {
        return detail(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", exception.getMessage(), request);
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    ProblemDetail forbidden(ForbiddenOperationException exception, HttpServletRequest request) {
        return detail(HttpStatus.FORBIDDEN, "ACCESS_DENIED", exception.getMessage(), request);
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail badRequest(InvalidRequestException exception, HttpServletRequest request) {
        log.warn("Hospital request rejected path={} reason={}", request.getRequestURI(), exception.getMessage());
        return detail(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException exception, HttpServletRequest request) {
        ProblemDetail problem = detail(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please correct the highlighted fields", request);
        problem.setProperty(
                "errors",
                exception.getBindingResult().getFieldErrors().stream()
                        .map(error -> java.util.Map.of("field", error.getField(),
                                "message", String.valueOf(error.getDefaultMessage())))
                        .toList()
        );
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail typeMismatch(MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        String message = "Invalid value for parameter " + exception.getName();
        return detail(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadableBody(HttpMessageNotReadableException exception, HttpServletRequest request) {
        return detail(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Request body is invalid or contains an unsupported value", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataConflict(DataIntegrityViolationException exception, HttpServletRequest request) {
        log.warn("Hospital data conflict path={}", request.getRequestURI());
        // Constraint name only: the database message can contain submitted values.
        String cause = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (cause.contains("foreign key")) {
            return detail(HttpStatus.CONFLICT, "RECORD_IN_USE",
                    "This record cannot be changed or deleted because it is linked to other records.", request);
        }
        return detail(HttpStatus.CONFLICT, "DUPLICATE_RECORD",
                "A hospital or facility record with the same unique value already exists", request);
    }

    /** Method-security denials (@PreAuthorize) are a 403, not an unexpected server error. */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ProblemDetail accessDenied(org.springframework.security.access.AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access refused path={}", request.getRequestURI());
        return com.tattvamedha.moms.common.exception.ProblemResponses.accessDenied(request);
    }

    /** Answers from other MOMS services (e.g. the file store refusing a file) keep their status and message. */
    @ExceptionHandler(com.tattvamedha.moms.common.exception.MomsException.class)
    ProblemDetail moms(com.tattvamedha.moms.common.exception.MomsException ex, HttpServletRequest request) {
        return com.tattvamedha.moms.common.exception.ProblemResponses.problem(ex.getStatus(), ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception exception, HttpServletRequest request) {
        var mistake = com.tattvamedha.moms.common.exception.ProblemResponses.forRequestMistake(exception, request);
        if (mistake.isPresent()) {
            return mistake.get();
        }
        log.error("Unhandled hospital request path={}", request.getRequestURI(), exception);
        return detail(HttpStatus.INTERNAL_SERVER_ERROR, "UNEXPECTED_ERROR",
                "Something went wrong. Please try again. If the issue continues, contact support with the reference ID.", request);
    }

    private ProblemDetail detail(HttpStatus status, String code, String message, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("success", false);
        problem.setProperty("code", code);
        problem.setProperty("message", message);
        problem.setProperty("correlationId", MDC.get("correlationId"));
        problem.setProperty("path", request.getRequestURI());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}

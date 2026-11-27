package com.tattvamedha.moms.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Friendly, stable answers (RFC 7807 problem details with a {@code code}) for request mistakes that Spring raises
 * before or around a controller: wrong ID format, unreadable JSON, missing parameter, wrong method, unknown path,
 * unsupported content type, concurrent edit, upload too large. Used by the services that keep their own
 * {@code @RestControllerAdvice} (the platform services get the same answers from {@link GlobalApiExceptionHandler}),
 * so none of these ever turns into a 500 or shows a parameter, header or class name.
 */
public final class ProblemResponses {

    private static final Logger log = LoggerFactory.getLogger(ProblemResponses.class);

    private ProblemResponses() {
    }

    /** A problem detail for a known request mistake, or empty when {@code ex} is something else. */
    public static Optional<ProblemDetail> forRequestMistake(Exception ex, HttpServletRequest request) {
        ProblemDetail pd;
        if (ex instanceof MethodArgumentTypeMismatchException m) {
            pd = problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "One of the values in this request is not valid.", request);
            pd.setProperty("errors", List.of(Map.of("field", m.getName(), "message", "Invalid value")));
        } else if (ex instanceof HttpMessageNotReadableException) {
            pd = problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "The submitted details could not be read. Please check them and try again.", request);
        } else if (ex instanceof MissingServletRequestParameterException m) {
            pd = problem(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER", "Some required information is missing.", request);
            pd.setProperty("errors", List.of(Map.of("field", m.getParameterName(), "message", "Required")));
        } else if (ex instanceof MissingRequestHeaderException m) {
            boolean hospital = m.getHeaderName().toLowerCase().contains("hospital");
            pd = problem(HttpStatus.BAD_REQUEST, hospital ? "HOSPITAL_CONTEXT_REQUIRED" : "MISSING_HEADER",
                    hospital ? "Please select a hospital first." : "The request is incomplete. Please reload the page and try again.", request);
        } else if (ex instanceof HttpRequestMethodNotSupportedException) {
            pd = problem(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "This action is not supported.", request);
        } else if (ex instanceof NoResourceFoundException) {
            pd = problem(HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested page or action does not exist.", request);
        } else if (ex instanceof HttpMediaTypeNotSupportedException) {
            pd = problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "This type of content is not accepted here.", request);
        } else if (ex instanceof ObjectOptimisticLockingFailureException) {
            pd = problem(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", "This record was changed by another user. Please reload and try again.", request);
        } else if (ex instanceof MaxUploadSizeExceededException
                || (ex instanceof org.springframework.web.multipart.MultipartException && String.valueOf(ex.getCause()).contains("SizeLimitExceeded"))) {
            pd = problem(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "This file exceeds the allowed upload size.", request);
        } else {
            return Optional.empty();
        }
        log.warn("Request rejected path={} status={} code={} cause={}", request.getRequestURI(), pd.getStatus(),
                pd.getProperties() == null ? null : pd.getProperties().get("code"), ex.getClass().getSimpleName());
        return Optional.of(pd);
    }

    /** A problem detail with a stable code, the request path and the correlation ID (for support, not for display). */
    public static ProblemDetail problem(HttpStatus status, String code, String message, HttpServletRequest request) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, message);
        pd.setTitle(status.getReasonPhrase());
        pd.setProperty("code", code);
        pd.setProperty("path", request.getRequestURI());
        String trace = com.tattvamedha.moms.common.web.TraceContext.currentTraceId();
        if (trace != null) {
            pd.setProperty("traceId", trace);
        }
        return pd;
    }

    /** Field errors as {@code [{field, message}]} (the shape every client reads). */
    public static List<Map<String, String>> fieldErrors(org.springframework.validation.BindingResult result) {
        return result.getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", e.getDefaultMessage() == null ? "Invalid value" : e.getDefaultMessage()))
                .toList();
    }

    /**
     * A refused request, told apart the same way as in the platform services: permissions that could not be
     * loaded yet (503, try again), a screen built from an older permission policy (403 ACCESS_CHANGED), or a
     * real lack of permission (403 ACCESS_DENIED).
     */
    public static ProblemDetail accessDenied(HttpServletRequest request) {
        if (com.tattvamedha.moms.common.authz.AuthzContext.unavailable(request)) {
            return problem(HttpStatus.SERVICE_UNAVAILABLE, "AUTHZ_UNAVAILABLE",
                    "Access checks are temporarily unavailable. Please try again shortly.", request);
        }
        if (com.tattvamedha.moms.common.authz.AuthzContext.clientStampOutdated(request)) {
            return problem(HttpStatus.FORBIDDEN, "ACCESS_CHANGED",
                    "Your access permissions have changed. Please refresh this page.", request);
        }
        return problem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You don't have permission to perform this action.", request);
    }
}

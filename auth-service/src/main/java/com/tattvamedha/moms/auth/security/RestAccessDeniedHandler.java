package com.tattvamedha.moms.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** Produces consistent JSON Problem Details for authorization failures. */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {
    private static final Logger log = LoggerFactory.getLogger(RestAccessDeniedHandler.class);
    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException exception) throws IOException {
        log.warn("Forbidden request rejected path={}", request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "urn:moms:auth:error:access_denied");
        body.put("title", "Forbidden");
        body.put("status", 403);
        boolean unavailable = com.tattvamedha.moms.common.authz.AuthzContext.unavailable(request);
        boolean changed = com.tattvamedha.moms.common.authz.AuthzContext.clientStampOutdated(request);
        if (unavailable) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            body.put("status", 503);
        }
        body.put("detail", unavailable ? "Access checks are temporarily unavailable. Please try again shortly."
                : changed ? "Your access permissions have changed. Please refresh this page."
                : "You do not have permission to perform this operation");
        body.put("instance", request.getRequestURI());
        body.put("code", unavailable ? "AUTHZ_UNAVAILABLE" : changed ? "ACCESS_CHANGED" : "ACCESS_DENIED");
        body.put("timestamp", Instant.now());
        body.put("correlationId", MDC.get("correlationId"));
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}

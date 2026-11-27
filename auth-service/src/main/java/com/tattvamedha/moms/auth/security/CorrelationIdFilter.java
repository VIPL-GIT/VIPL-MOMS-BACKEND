package com.tattvamedha.moms.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Adds a correlation identifier to every request, response and log entry. */
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {
    private static final Logger log =
            LoggerFactory.getLogger(CorrelationIdFilter.class);
    public static final String HEADER = "X-Correlation-Id";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {
        String correlationId = request.getHeader(HEADER);
        if (correlationId == null
                || correlationId.isBlank()
                || correlationId.length() > 100) {
            correlationId = UUID.randomUUID().toString();
        }

        MDC.put("correlationId", correlationId);
        response.setHeader(HEADER, correlationId);

        long startedNanos = System.nanoTime();
        boolean authPath = request.getRequestURI().startsWith("/api/v1/auth/")
                || request.getRequestURI().startsWith("/api/v1/public/");
        if (authPath) {
            log.info(
                    "Auth HTTP request started method={} path={} deviceInstallationHeaderPresent={} authorizationHeaderPresent={}",
                    request.getMethod(),
                    request.getRequestURI(),
                    request.getHeader("X-Device-Installation-ID") != null,
                    request.getHeader("Authorization") != null);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMillis = (System.nanoTime() - startedNanos) / 1_000_000L;
            if (authPath) {
                log.info(
                        "Auth HTTP request completed method={} path={} status={} durationMs={}",
                        request.getMethod(), request.getRequestURI(),
                        response.getStatus(), durationMillis);
            } else {
                log.debug(
                        "Completed request method={} path={} status={} durationMs={}",
                        request.getMethod(), request.getRequestURI(),
                        response.getStatus(), durationMillis);
            }
            MDC.remove("correlationId");
        }
    }
}

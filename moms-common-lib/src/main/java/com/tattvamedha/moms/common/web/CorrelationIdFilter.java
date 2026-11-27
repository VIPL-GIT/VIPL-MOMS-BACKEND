package com.tattvamedha.moms.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts an incoming correlation ID (from the gateway or a calling service) or creates one, and exposes it in the
 * MDC and the response header. Incoming values are length/charset restricted to prevent log injection.
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._-]{8,100}");

    private final String serviceName;

    public CorrelationIdFilter(String serviceName) {
        this.serviceName = serviceName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(TraceContext.HEADER);
        String id = incoming != null && SAFE.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        MDC.put(TraceContext.MDC_KEY, id);
        MDC.put("service", serviceName);
        response.setHeader(TraceContext.HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(TraceContext.MDC_KEY);
            MDC.remove("service");
            MDC.remove("tenantId");
            MDC.remove("hospitalId");
        }
    }
}

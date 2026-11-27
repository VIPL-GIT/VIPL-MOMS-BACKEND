package com.tattvamedha.moms.gateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.tattvamedha.moms.gateway.exception.GatewayErrorResponseWriter;
import com.tattvamedha.moms.gateway.filter.GatewayRequestLoggingFilter;

import reactor.core.publisher.Mono;

/**
 * Returns a structured 403 response when an authenticated request is forbidden.
 */
@Component
public class GatewayAccessDeniedHandler implements ServerAccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayAccessDeniedHandler.class);

    private final GatewayErrorResponseWriter errorWriter;

    public GatewayAccessDeniedHandler(GatewayErrorResponseWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException denied) {
        String correlationId = GatewayRequestLoggingFilter.correlationId(exchange);

        log.warn(
                "Gateway access denied correlationId={} method={} path={} exceptionType={}",
                correlationId,
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                denied == null ? "unknown" : denied.getClass().getSimpleName()
        );

        return errorWriter.write(
                exchange,
                HttpStatus.FORBIDDEN,
                "GATEWAY_ACCESS_DENIED",
                "Access denied",
                "The authenticated account is not allowed to access this endpoint."
        );
    }
}

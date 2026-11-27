package com.tattvamedha.moms.gateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.tattvamedha.moms.gateway.exception.GatewayErrorResponseWriter;
import com.tattvamedha.moms.gateway.filter.GatewayRequestLoggingFilter;

import reactor.core.publisher.Mono;

/**
 * Returns a structured 401 response for gateway authentication failures.
 */
@Component
public class GatewayAuthenticationEntryPoint implements ServerAuthenticationEntryPoint {

    private static final Logger log = LoggerFactory.getLogger(GatewayAuthenticationEntryPoint.class);

    private final GatewayErrorResponseWriter errorWriter;

    public GatewayAuthenticationEntryPoint(GatewayErrorResponseWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public Mono<Void> commence(
            ServerWebExchange exchange,
            AuthenticationException exception) {

        String correlationId = GatewayRequestLoggingFilter.correlationId(exchange);
        String path = exchange.getRequest().getPath().value();
        String authorization = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        boolean bearerPresent = authorization != null && authorization.startsWith("Bearer ");

        String code = bearerPresent
                ? "GATEWAY_INVALID_ACCESS_TOKEN"
                : "GATEWAY_AUTHENTICATION_REQUIRED";

        String detail = bearerPresent
                ? "The Bearer access token is invalid, expired, or could not be verified."
                : "A valid Bearer access token is required for this endpoint.";

        log.warn(
                "Gateway authentication rejected correlationId={} method={} path={} code={} bearerPresent={} exceptionType={}",
                correlationId,
                exchange.getRequest().getMethod(),
                path,
                code,
                bearerPresent,
                exception == null ? "unknown" : exception.getClass().getSimpleName()
        );

        return errorWriter.write(
                exchange,
                HttpStatus.UNAUTHORIZED,
                code,
                "Authentication failed",
                detail
        );
    }
}

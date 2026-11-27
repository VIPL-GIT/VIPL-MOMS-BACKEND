package com.tattvamedha.moms.gateway.exception;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.gateway.filter.GatewayRequestLoggingFilter;

import reactor.core.publisher.Mono;

/**
 * Writes consistent problem-style JSON errors directly from the API Gateway.
 *
 * <p>No access tokens, OTPs, setup tokens, passwords, refresh tokens, request
 * bodies, or biometric data are included in gateway error responses.</p>
 */
@Component
public class GatewayErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public GatewayErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Mono<Void> write(
            ServerWebExchange exchange,
            HttpStatus status,
            String code,
            String title,
            String detail) {

        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return response.setComplete();
        }

        String correlationId = GatewayRequestLoggingFilter.correlationId(exchange);

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(
                GatewayRequestLoggingFilter.CORRELATION_ID_HEADER,
                correlationId
        );

        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("timestamp", Instant.now().toString());
        problem.put("status", status.value());
        problem.put("code", code);
        problem.put("title", title);
        problem.put("detail", detail);
        problem.put("method", exchange.getRequest().getMethod().name());
        problem.put("path", exchange.getRequest().getPath().value());
        problem.put("correlationId", correlationId);

        byte[] body = serialize(problem);
        response.getHeaders().setContentLength(body.length);
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    private byte[] serialize(Map<String, Object> problem) {
        try {
            return objectMapper.writeValueAsBytes(problem);
        } catch (JsonProcessingException ex) {
            String fallback = "{\"status\":500,\"code\":\"GATEWAY_ERROR_RESPONSE_FAILURE\","
                    + "\"title\":\"Gateway error\","
                    + "\"detail\":\"The gateway could not create an error response.\"}";
            return fallback.getBytes(StandardCharsets.UTF_8);
        }
    }
}

package com.tattvamedha.moms.gateway.exception;

import java.net.ConnectException;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;

import com.tattvamedha.moms.gateway.filter.GatewayRequestLoggingFilter;

import reactor.core.publisher.Mono;

/**
 * Last-resort handler for exceptions raised inside the API Gateway itself.
 * Normal downstream HTTP error responses are not rewritten by this handler.
 */
@Component
public class GatewayUnhandledExceptionHandler implements WebExceptionHandler, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayUnhandledExceptionHandler.class);

    private final GatewayErrorResponseWriter errorWriter;

    public GatewayUnhandledExceptionHandler(GatewayErrorResponseWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public int getOrder() {
        // Run before Spring Boot's default reactive error handler.
        return -2;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(error);
        }

        ErrorDescriptor descriptor = describe(error);
        String correlationId = GatewayRequestLoggingFilter.correlationId(exchange);

        log.error(
                "Unhandled gateway exception correlationId={} method={} path={} status={} code={} exceptionType={} message={}",
                correlationId,
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                descriptor.status().value(),
                descriptor.code(),
                error.getClass().getSimpleName(),
                safeMessage(error.getMessage())
        );

        return errorWriter.write(
                exchange,
                descriptor.status(),
                descriptor.code(),
                descriptor.title(),
                descriptor.detail()
        );
    }

    private ErrorDescriptor describe(Throwable error) {
        if (error instanceof ResponseStatusException responseStatus) {
            HttpStatus status = HttpStatus.resolve(responseStatus.getStatusCode().value());
            if (status == null) {
                status = HttpStatus.INTERNAL_SERVER_ERROR;
            }
            return new ErrorDescriptor(
                    status,
                    "GATEWAY_HTTP_ERROR",
                    status.getReasonPhrase(),
                    "The gateway could not complete the request."
            );
        }

        Throwable root = rootCause(error);
        if (root instanceof ConnectException) {
            return new ErrorDescriptor(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DOWNSTREAM_SERVICE_UNAVAILABLE",
                    "Service unavailable",
                    "The requested service is temporarily unavailable. Please try again shortly."
            );
        }

        if (root instanceof TimeoutException) {
            return new ErrorDescriptor(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "DOWNSTREAM_SERVICE_TIMEOUT",
                    "Gateway timeout",
                    "The requested service did not respond in time. Please try again."
            );
        }

        return new ErrorDescriptor(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "GATEWAY_INTERNAL_ERROR",
                "Gateway error",
                "The API Gateway could not complete the request."
        );
    }

    private Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "n/a";
        }
        String normalized = message.replaceAll("[\\r\\n\\t]", " ");
        return normalized.length() <= 300
                ? normalized
                : normalized.substring(0, 300) + "...";
    }

    private record ErrorDescriptor(
            HttpStatus status,
            String code,
            String title,
            String detail
    ) {
    }
}

package com.tattvamedha.moms.gateway.filter;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import com.tattvamedha.moms.gateway.security.GatewayPublicPathMatcher;

import reactor.core.publisher.Mono;

/**
 * Establishes a correlation ID and logs gateway request/response metadata.
 *
 * <p>This is a WebFilter rather than a Gateway GlobalFilter so authentication
 * failures rejected by Spring Security are logged as well.</p>
 *
 * <p>Sensitive headers and bodies are intentionally never logged.</p>
 */
@Component
public class GatewayRequestLoggingFilter implements WebFilter, Ordered {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String CORRELATION_ID_ATTRIBUTE =
            GatewayRequestLoggingFilter.class.getName() + ".correlationId";

    private static final Logger log = LoggerFactory.getLogger(GatewayRequestLoggingFilter.class);
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final GatewayPublicPathMatcher publicPathMatcher;

    public GatewayRequestLoggingFilter(GatewayPublicPathMatcher publicPathMatcher) {
        this.publicPathMatcher = publicPathMatcher;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        long startedNanos = System.nanoTime();
        String correlationId = resolveCorrelationId(exchange);
        String path = exchange.getRequest().getPath().value();
        boolean publicPath = publicPathMatcher.isPublic(path);
        boolean bearerPresent = hasBearerToken(exchange.getRequest().getHeaders());

        exchange.getAttributes().put(CORRELATION_ID_ATTRIBUTE, correlationId);
        exchange.getResponse().getHeaders().set(CORRELATION_ID_HEADER, correlationId);

        ServerWebExchange correlatedExchange = exchange.mutate()
                .request(request -> request.headers(headers ->
                        headers.set(CORRELATION_ID_HEADER, correlationId)))
                .build();
        correlatedExchange.getAttributes().put(CORRELATION_ID_ATTRIBUTE, correlationId);

        log.info(
                "Gateway request started correlationId={} method={} path={} publicPath={} bearerPresent={} queryPresent={}",
                correlationId,
                exchange.getRequest().getMethod(),
                path,
                publicPath,
                bearerPresent,
                exchange.getRequest().getURI().getRawQuery() != null
        );

        return chain.filter(correlatedExchange)
                .doOnError(error -> log.error(
                        "Gateway request failed correlationId={} method={} path={} durationMs={} exceptionType={} message={}",
                        correlationId,
                        exchange.getRequest().getMethod(),
                        path,
                        elapsedMillis(startedNanos),
                        error.getClass().getSimpleName(),
                        safeMessage(error.getMessage())
                ))
                .doFinally(signal -> {
                    HttpStatusCode status = exchange.getResponse().getStatusCode();
                    log.info(
                            "Gateway request completed correlationId={} method={} path={} status={} durationMs={} signal={}",
                            correlationId,
                            exchange.getRequest().getMethod(),
                            path,
                            status == null ? 0 : status.value(),
                            elapsedMillis(startedNanos),
                            signal
                    );
                });
    }

    public static String correlationId(ServerWebExchange exchange) {
        Object attribute = exchange.getAttribute(CORRELATION_ID_ATTRIBUTE);
        if (attribute instanceof String value && !value.isBlank()) {
            return value;
        }

        String header = exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER);
        if (header != null && SAFE_CORRELATION_ID.matcher(header).matches()) {
            return header;
        }

        return UUID.randomUUID().toString();
    }

    private String resolveCorrelationId(ServerWebExchange exchange) {
        String incoming = exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER);
        if (incoming != null && SAFE_CORRELATION_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }

    private boolean hasBearerToken(HttpHeaders headers) {
        String authorization = headers.getFirst(HttpHeaders.AUTHORIZATION);
        return authorization != null && authorization.startsWith("Bearer ");
    }

    private long elapsedMillis(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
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
}

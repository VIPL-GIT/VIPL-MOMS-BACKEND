package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.common.client.ServiceCircuitBreakers;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.web.TraceContext;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Calls a module's ordinary API <em>as the signed-in user</em>: their own bearer token and working hospital are
 * forwarded, so the owning service applies its usual permission, hospital, care-team and ward checks. The dashboard
 * therefore never shows a row the person could not open in that module, and never widens access.
 *
 * <p>Short timeouts and a per-service circuit keep one slow service from holding up the whole dashboard.</p>
 */
@Component
public class DelegatedClient {

    private static final Logger log = LoggerFactory.getLogger(DelegatedClient.class);
    private static final ParameterizedTypeReference<Object> ANY = new ParameterizedTypeReference<>() { };

    private final RestClient rest;
    private final ServiceCircuitBreakers breakers = new ServiceCircuitBreakers(5, Duration.ofSeconds(15));

    public DelegatedClient(LoadBalancerClient loadBalancer, LoadBalancerRequestFactory requests,
                           @Value("${moms.dashboard.connect-timeout-ms:1500}") int connectTimeout,
                           @Value("${moms.dashboard.read-timeout-ms:4000}") int readTimeout) {
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeout))
                .version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(readTimeout));
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancer, requests))
                .build();
    }

    /** The caller's credentials and context, captured on the request thread. */
    public record Caller(String authorization, UUID hospitalId, String traceId, AtomicInteger calls) {
    }

    /** Why a source gave no data. */
    public static final class SourceException extends RuntimeException {
        private final int status;

        public SourceException(int status, String message) {
            super(message);
            this.status = status;
        }

        /** HTTP status from the source, or 0 when it could not be reached. */
        public int status() {
            return status;
        }
    }

    /**
     * GET {@code path} on {@code service} as the caller and return the body's {@code data} (MOMS envelope) or the
     * body itself (plain pages).
     */
    public Object get(Caller caller, String service, String path, Map<String, ?> query) {
        if (!breakers.allow(service)) {
            throw new SourceException(0, "Source temporarily unavailable");
        }
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString("http://" + service + path);
        if (query != null) {
            query.forEach((k, v) -> {
                if (v != null) {
                    b.queryParam(k, v);
                }
            });
        }
        URI uri = b.build().encode().toUri();
        caller.calls().incrementAndGet();
        try {
            Object body = rest.get().uri(uri).headers(h -> {
                h.set("Authorization", caller.authorization());
                if (caller.hospitalId() != null) {
                    h.set(ScopeResolver.HOSPITAL_HEADER, caller.hospitalId().toString());
                }
                if (caller.traceId() != null) {
                    h.set(TraceContext.HEADER, caller.traceId());
                }
            }).retrieve().body(ANY);
            breakers.onSuccess(service);
            return unwrap(body);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError()) {
                breakers.onSuccess(service);
            } else {
                breakers.onFailure(service);
            }
            log.info("Dashboard source answered status={} service={} path={}", ex.getStatusCode().value(), service, path);
            throw new SourceException(ex.getStatusCode().value(), "Source answered " + ex.getStatusCode().value());
        } catch (ResourceAccessException ex) {
            breakers.onFailure(service);
            log.warn("Dashboard source unreachable service={} path={}", service, path);
            throw new SourceException(0, "Source temporarily unavailable");
        }
    }

    @SuppressWarnings("unchecked")
    static Object unwrap(Object body) {
        if (body instanceof Map<?, ?> m && m.containsKey("success") && m.containsKey("data")) {
            return m.get("data");
        }
        return body;
    }

    // ------------------------------------------------------------------ helpers for page and list bodies

    /** Rows of a page ({@code content}) or of a plain list. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> rows(Object body) {
        if (body instanceof List<?> l) {
            return (List<Map<String, Object>>) l;
        }
        if (body instanceof Map<?, ?> m && m.get("content") instanceof List<?> l) {
            return (List<Map<String, Object>>) l;
        }
        return List.of();
    }

    /** Total rows of a page ({@code totalElements} or {@code total}), or the size of a plain list. */
    public static long total(Object body) {
        if (body instanceof List<?> l) {
            return l.size();
        }
        if (body instanceof Map<?, ?> m) {
            Object t = m.containsKey("totalElements") ? m.get("totalElements") : m.get("total");
            if (t instanceof Number n) {
                return n.longValue();
            }
            if (m.get("content") instanceof List<?> l) {
                return l.size();
            }
        }
        return 0;
    }
}

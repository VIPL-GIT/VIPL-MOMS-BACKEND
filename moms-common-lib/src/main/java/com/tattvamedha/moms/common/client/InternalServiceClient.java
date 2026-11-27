package com.tattvamedha.moms.common.client;

import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import com.tattvamedha.moms.common.web.TraceContext;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Service-to-service HTTP client. Resolves services through Eureka ({@code http://service-name/...}), attaches a
 * service token, the tenant/hospital scope and the correlation ID, and translates failures into explicit
 * {@link ExternalServiceException}s (never silently swallowed).
 *
 * <p>Timeouts are configured on the underlying request factory (see platform auto-configuration).
 */
public class InternalServiceClient {

    private static final Logger log = LoggerFactory.getLogger(InternalServiceClient.class);

    private final RestClient restClient;
    private final ServiceTokenIssuer tokens;
    private final ServiceCircuitBreakers breakers;

    public InternalServiceClient(RestClient restClient, ServiceTokenIssuer tokens) {
        this(restClient, tokens, new ServiceCircuitBreakers(5, java.time.Duration.ofSeconds(10)));
    }

    public InternalServiceClient(RestClient restClient, ServiceTokenIssuer tokens, ServiceCircuitBreakers breakers) {
        this.restClient = restClient;
        this.tokens = tokens;
        this.breakers = breakers;
    }

    private void admit(String service) {
        if (!breakers.allow(service)) {
            throw new ExternalServiceException(friendly(service) + " is temporarily unavailable. Please try again shortly.");
        }
    }

    /** 5xx, timeouts and connection failures count against the circuit; 4xx answers mean the service is healthy. */
    private void record(String service, RuntimeException failure) {
        if (failure instanceof RestClientResponseException r && r.getStatusCode().is4xxClientError()) {
            breakers.onSuccess(service);
        } else {
            breakers.onFailure(service);
        }
    }

    private static boolean connectFailure(ResourceAccessException ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof java.net.ConnectException || t instanceof java.net.UnknownHostException) {
                return true;
            }
        }
        return false;
    }

    /** GET returning empty on 404, throwing on any other failure. */
    public <T> Optional<T> getOptional(String service, String path, UUID tenantId, UUID hospitalId,
                                       ParameterizedTypeReference<T> type) {
        admit(service);
        // Bounded retry: a GET is safe to repeat, but only once and only when the connection itself failed
        // (the load balancer may pick a healthy instance). A read timeout is not retried: the first call may
        // still be running, and retrying would double the load on a struggling service.
        for (int attempt = 1; ; attempt++) {
            try {
                Optional<T> result = Optional.ofNullable(restClient.get()
                        .uri("http://" + service + path)
                        .headers(h -> headers(h, tenantId, hospitalId, null))
                        .retrieve()
                        .body(type));
                breakers.onSuccess(service);
                return result;
            } catch (HttpClientErrorException.NotFound ex) {
                breakers.onSuccess(service);
                return Optional.empty();
            } catch (RestClientResponseException ex) {
                record(service, ex);
                throw translate(service, ex.getStatusCode(), ex);
            } catch (ResourceAccessException ex) {
                if (attempt == 1 && connectFailure(ex)) {
                    log.warn("Connection failed, retrying once service={} path={}", service, path);
                    sleepQuietly(50 + java.util.concurrent.ThreadLocalRandom.current().nextInt(100));
                    continue;
                }
                record(service, ex);
                log.error("Service unreachable service={} path={} attempts={}", service, path, attempt);
                throw new ExternalServiceException(friendly(service) + " is temporarily unavailable. Please try again shortly.");
            }
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /** POST with idempotency key; returns the response body. */
    public <T> T post(String service, String path, UUID tenantId, UUID hospitalId, String idempotencyKey,
                      Object body, ParameterizedTypeReference<T> type) {
        admit(service);
        try {
            T result = restClient.post()
                    .uri("http://" + service + path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> headers(h, tenantId, hospitalId, idempotencyKey))
                    .body(body)
                    .retrieve()
                    .body(type);
            breakers.onSuccess(service);
            return result;
        } catch (RestClientResponseException ex) {
            record(service, ex);
            throw translate(service, ex.getStatusCode(), ex);
        } catch (ResourceAccessException ex) {
            record(service, ex);
            log.error("Service unreachable service={} path={}", service, path);
            throw new ExternalServiceException(friendly(service) + " is temporarily unavailable. Please try again shortly.");
        }
    }

    /** Raw JSON POST used by the outbox relay. */
    public void postJson(String service, String path, UUID tenantId, UUID hospitalId, String idempotencyKey, String json) {
        admit(service);
        try {
            restClient.post()
                    .uri("http://" + service + path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> headers(h, tenantId, hospitalId, idempotencyKey))
                    .body(json)
                    .retrieve()
                    .toBodilessEntity();
            breakers.onSuccess(service);
        } catch (RestClientResponseException ex) {
            record(service, ex);
            throw translate(service, ex.getStatusCode(), ex);
        } catch (ResourceAccessException ex) {
            record(service, ex);
            throw new ExternalServiceException(friendly(service) + " is temporarily unavailable. Please try again shortly.");
        }
    }

    private void headers(org.springframework.http.HttpHeaders h, UUID tenantId, UUID hospitalId, String idem) {
        h.setBearerAuth(tokens.token());
        if (tenantId != null) {
            h.set(ScopeResolver.TENANT_HEADER, tenantId.toString());
        }
        if (hospitalId != null) {
            h.set(ScopeResolver.HOSPITAL_HEADER, hospitalId.toString());
        }
        String trace = TraceContext.currentTraceId();
        if (trace != null) {
            h.set(TraceContext.HEADER, trace);
        }
        if (idem != null) {
            h.set("Idempotency-Key", idem);
        }
    }

    /** Business text a MOMS service wrote for users may be passed on; anything technical never is. */
    private static final java.util.regex.Pattern TECHNICAL = java.util.regex.Pattern.compile(
            "(?i)(exception|java\\.|jakarta\\.|org\\.|sql|constraint|duplicate key|stack|null|http://|https://|localhost|-service)");

    static MomsException translate(String service, HttpStatusCode status, Exception ex) {
        log.warn("Downstream call failed service={} status={}", service, status.value());
        if (status.value() == 409 || status.value() == 422 || status.value() == 400 || status.value() == 404) {
            // The other service's own business answer ("This appointment is cancelled", code APPOINTMENT_NOT_OPEN) is
            // what the user needs; it is reused when it is safe text, otherwise a neutral sentence is shown.
            String code = "DOWNSTREAM_REJECTED";
            String message = "This request could not be completed because a related record does not allow it.";
            if (ex instanceof org.springframework.web.client.RestClientResponseException rex) {
                try {
                    var body = JSON.readTree(rex.getResponseBodyAsString());
                    String c = body.path("code").asText("");
                    String m = body.path("message").asText(body.path("detail").asText(""));
                    if (c.matches("[A-Z][A-Z0-9_]{2,60}")) {
                        code = c;
                    }
                    if (!m.isBlank() && m.length() <= 300 && !TECHNICAL.matcher(m).find()) {
                        message = m;
                    }
                } catch (RuntimeException ignored) {
                    // not JSON: keep the neutral text
                }
            }
            int s = status.value() == 404 ? 422 : status.value(); // a missing related record is a business rule here
            return new MomsException(HttpStatus.valueOf(s), code, message);
        }
        if (status.value() == 401 || status.value() == 403) {
            log.error("Service-to-service authorization failed service={} status={}", service, status.value());
            return new ExternalServiceException("DOWNSTREAM_AUTH_FAILED",
                    friendly(service) + " is temporarily unavailable. Please try again shortly.");
        }
        return new ExternalServiceException(friendly(service) + " is temporarily unavailable. Please try again shortly.");
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    /** The module name a user recognises ("Billing", "Laboratory"), never the internal service ID. */
    static String friendly(String service) {
        return switch (service) {
            case "healthcare-consumer-service" -> "Patient records";
            case "healthcare-service-catalog-service" -> "The service catalogue";
            case "administration-service" -> "Staff administration";
            case "auth-service" -> "Sign-in";
            default -> {
                String base = service.replace("-service", "").replace('-', ' ');
                yield Character.toUpperCase(base.charAt(0)) + base.substring(1);
            }
        };
    }
}

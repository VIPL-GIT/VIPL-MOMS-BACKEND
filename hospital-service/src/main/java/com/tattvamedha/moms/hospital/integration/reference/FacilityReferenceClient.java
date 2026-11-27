package com.tattvamedha.moms.hospital.integration.reference;

import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import com.tattvamedha.moms.hospital.exception.ServiceUnavailableException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks the services that store facility IDs whether a record is still referenced, before it is permanently deleted.
 *
 * <ul>
 *   <li>admission-service keeps {@code ward_beds.bed_id} (ward mapping, occupancy and admission history hang off it);</li>
 *   <li>department-service keeps {@code department_location_mappings.service_location_id}.</li>
 * </ul>
 *
 * <p>Fail closed: if a service cannot answer, deletion is refused, because a record that is still referenced
 * elsewhere must never disappear. Calls use a short-lived service token (authority {@code internal.service}).</p>
 */
@Component
public class FacilityReferenceClient {

    private static final Logger log = LoggerFactory.getLogger(FacilityReferenceClient.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    public FacilityReferenceClient(
            LoadBalancerClient loadBalancerClient,
            LoadBalancerRequestFactory requestFactory,
            @Value("${moms.security.jwt-secret}") String secret,
            @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
            @Value("${moms.facility.reference-check.timeout-ms:4000}") int timeoutMs) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, 2000)));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, requestFactory))
                .build();
        this.tokens = new ServiceTokenIssuer(secret, "hospital-service", issuer,
                List.of("moms-platform", "department-service"));
    }

    /** Number of admission-service ward mappings (current or historical) that point at this physical bed. */
    public long admissionBedReferences(UUID tenantId, UUID hospitalId, UUID bedId) {
        return count("admission-service", "Admission service",
                "/api/v1/admissions/internal/references/beds/" + bedId, tenantId, hospitalId);
    }

    /** Number of department-service location mappings that point at this service location. */
    public long departmentLocationReferences(UUID tenantId, UUID hospitalId, UUID locationId) {
        return count("department-service", "Department service",
                "/api/v1/departments/internal/references/service-locations/" + locationId, tenantId, hospitalId);
    }

    private long count(String service, String label, String path, UUID tenantId, UUID hospitalId) {
        long started = System.nanoTime();
        try {
            Map<String, Object> body = client.get()
                    .uri("http://" + service + path)
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        h.set(ScopeResolver.TENANT_HEADER, tenantId.toString());
                        h.set(ScopeResolver.HOSPITAL_HEADER, hospitalId.toString());
                        String correlationId = MDC.get("correlationId");
                        if (correlationId != null) {
                            h.set("X-Correlation-ID", correlationId);
                        }
                    })
                    .retrieve()
                    .body(MAP);
            long references = extractCount(body);
            log.debug("Reference check service={} references={} tookMs={}", service, references, elapsedMs(started));
            return references;
        } catch (RestClientException | IllegalStateException ex) {
            log.error("Reference check failed service={} path={} tookMs={} cause={}", service, path, elapsedMs(started),
                    ex.getClass().getSimpleName());
            throw new ServiceUnavailableException(label + " could not confirm that this record is unused, so it was not "
                    + "deleted. Please try again shortly.");
        }
    }

    /** Accepts both the bare body {@code {"references":n}} and the platform envelope {@code {"data":{...}}}. */
    @SuppressWarnings("unchecked")
    private static long extractCount(Map<String, Object> body) {
        if (body == null) {
            throw new IllegalStateException("empty reference response");
        }
        Object data = body.get("data");
        Map<String, Object> payload = data instanceof Map<?, ?> m ? (Map<String, Object>) m : body;
        Object value = payload.get("references");
        if (!(value instanceof Number number)) {
            throw new IllegalStateException("reference count missing");
        }
        return number.longValue();
    }

    private static long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}

package com.tattvamedha.moms.department.integration;

import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import com.tattvamedha.moms.department.exception.ServiceUnavailableException;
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
 * Asks every service that stores department IDs whether a department is still referenced, through the shared
 * {@code GET /internal/references/department/{id}} contract. Fails closed: no answer means no deletion.
 */
@Component
public class DepartmentReferenceClient {

    private static final Logger log = LoggerFactory.getLogger(DepartmentReferenceClient.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    /** Services holding department IDs, with what the department is used for there (shown to the user). */
    public static final List<Map.Entry<String, String>> HOLDERS = List.of(
            Map.entry("administration-service", "staff assignments or shifts"),
            Map.entry("hospital-service", "rooms or service locations"),
            Map.entry("admission-service", "wards or admissions"),
            Map.entry("appointment-service", "doctor schedules or appointments"),
            Map.entry("treatment-service", "patient encounters or referrals"),
            Map.entry("billing-service", "patient charges"),
            Map.entry("healthcare-service-catalog-service", "the service catalogue"),
            Map.entry("inventory-service", "stores, stock issues or assets"),
            Map.entry("auth-service", "user role assignments or primary departments"));

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    public DepartmentReferenceClient(LoadBalancerClient loadBalancerClient, LoadBalancerRequestFactory requestFactory,
                                     @Value("${moms.security.jwt-secret}") String secret,
                                     @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                                     @Value("${moms.department.reference-check.timeout-ms:4000}") int timeoutMs) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, 2000)));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, requestFactory)).build();
        this.tokens = new ServiceTokenIssuer(secret, "department-service", issuer,
                List.of("moms-platform", "hospital-service", "administration-service"));
    }

    /** The holders in the shared reference-check form, for the deletion tombstone and reconciler. */
    public static List<com.tattvamedha.moms.common.reference.ReferenceChecker.Remote> remotes() {
        return HOLDERS.stream()
                .map(h -> new com.tattvamedha.moms.common.reference.ReferenceChecker.Remote(h.getKey(), "department", h.getValue()))
                .toList();
    }

    public long references(String service, UUID departmentId, UUID tenantId, UUID hospitalId) {
        long started = System.nanoTime();
        try {
            Map<String, Object> body = client.get()
                    .uri("http://" + service + "/internal/references/department/" + departmentId)
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        if (tenantId != null) h.set(ScopeResolver.TENANT_HEADER, tenantId.toString());
                        if (hospitalId != null) h.set(ScopeResolver.HOSPITAL_HEADER, hospitalId.toString());
                        String correlationId = MDC.get("correlationId");
                        if (correlationId != null) h.set("X-Correlation-ID", correlationId);
                    })
                    .retrieve().body(MAP);
            Object data = body == null ? null : body.get("data");
            Object value = (data instanceof Map<?, ?> m ? m : body == null ? Map.of() : body).get("references");
            if (!(value instanceof Number n)) {
                throw new IllegalStateException("reference count missing");
            }
            log.debug("Department reference check service={} references={} tookMs={}", service, n, (System.nanoTime() - started) / 1_000_000);
            return n.longValue();
        } catch (RestClientException | IllegalStateException ex) {
            log.error("Department reference check failed service={} cause={}", service, ex.getClass().getSimpleName());
            String name = service.replace("-service", "").replace('-', ' ');
            throw new ServiceUnavailableException(Character.toUpperCase(name.charAt(0)) + name.substring(1)
                    + " service could not confirm that this department is unused, so it was not deleted. Please try again shortly.");
        }
    }
}

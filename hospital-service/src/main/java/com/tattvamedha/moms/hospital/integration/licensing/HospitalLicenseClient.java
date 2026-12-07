package com.tattvamedha.moms.hospital.integration.licensing;

import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Hospital licences, held in tenant-service (service token). Every hospital that is created or brought back into
 * service takes one of its organisation's purchased licences; tenant-service decides under a database lock, so the
 * limit cannot be bypassed by the portal, by direct API calls or by requests sent at the same moment.
 *
 * <p>If tenant-service cannot be reached, hospital creation and reactivation are refused (they are never allowed
 * without a licence check). {@code moms.licensing.enforcement.enabled=false} switches licensing off entirely (the
 * rollback switch).
 */
@Component
public class HospitalLicenseClient {

    private static final Logger log = LoggerFactory.getLogger(HospitalLicenseClient.class);

    public record Allocation(UUID allocationId, UUID licenseId, int licenseNumber, UUID subscriptionId, UUID hospitalId, boolean created) {
    }

    public record Holding(boolean licensed, UUID allocationId, Integer licenseNumber, String licenseStatus, String subscriptionStatus) {
    }

    private final RestClient client;
    private final ServiceTokenIssuer tokens;
    private final boolean enabled;

    public HospitalLicenseClient(ObjectProvider<LoadBalancerClient> loadBalancer, ObjectProvider<LoadBalancerRequestFactory> requests,
                                 @Value("${moms.security.jwt-secret}") String secret,
                                 @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                                 @Value("${moms.licensing.enforcement.enabled:true}") boolean enabled,
                                 @Value("${moms.licensing.base-url:http://tenant-service}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        RestClient.Builder b = RestClient.builder().requestFactory(factory).baseUrl(baseUrl);
        LoadBalancerClient lb = loadBalancer.getIfAvailable();
        LoadBalancerRequestFactory rf = requests.getIfAvailable();
        if (lb != null && rf != null && baseUrl.startsWith("http://tenant-service")) b.requestInterceptor(new LoadBalancerInterceptor(lb, rf));
        this.client = b.build();
        this.tokens = new ServiceTokenIssuer(secret, "hospital-service", issuer, List.of("moms-platform", "tenant-service"));
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public Allocation allocate(UUID tenantId, UUID hospitalId, String hospitalName, String idempotencyKey, UUID actorId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId);
        body.put("hospitalId", hospitalId);
        body.put("hospitalName", hospitalName);
        body.put("idempotencyKey", idempotencyKey);
        body.put("actorId", actorId);
        body.put("actorName", actorName());
        return call(() -> client.post().uri("/api/v1/internal/licensing/allocations").headers(h -> h.setBearerAuth(tokens.token()))
                .body(body).retrieve().body(Allocation.class));
    }

    public boolean release(UUID tenantId, UUID hospitalId, String kind, String reason, UUID actorId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId);
        body.put("hospitalId", hospitalId);
        body.put("kind", kind);
        body.put("reason", reason);
        body.put("actorId", actorId);
        body.put("actorName", actorName());
        Map<String, Object> r = call(() -> client.post().uri("/api/v1/internal/licensing/allocations/release")
                .headers(h -> h.setBearerAuth(tokens.token())).body(body).retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() { }));
        return r != null && Boolean.TRUE.equals(r.get("released"));
    }

    public Holding holding(UUID tenantId, UUID hospitalId) {
        return call(() -> client.get().uri("/api/v1/internal/licensing/hospitals/{h}?tenantId={t}", hospitalId, tenantId)
                .headers(h -> h.setBearerAuth(tokens.token())).retrieve().body(Holding.class));
    }

    public Map<String, Object> legacyMigration(UUID tenantId, List<Map<String, Object>> hospitals) {
        return call(() -> client.post().uri("/api/v1/internal/licensing/legacy-migration").headers(h -> h.setBearerAuth(tokens.token()))
                .body(Map.of("tenantId", tenantId, "hospitals", hospitals)).retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() { }));
    }

    private <T> T call(java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            // tenant-service's own answer (no licence left, subscription expired...): pass its code and message on.
            String code = "LICENSING_REFUSED";
            String message = "The hospital licence could not be confirmed.";
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> n = e.getResponseBodyAs(Map.class);
                if (n != null && n.get("code") != null) code = String.valueOf(n.get("code"));
                if (n != null && n.get("detail") != null) message = String.valueOf(n.get("detail"));
                else if (n != null && n.get("message") != null) message = String.valueOf(n.get("message"));
            } catch (RuntimeException ignored) {
                // keep the generic message
            }
            HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
            if (status == null || status.is5xxServerError() || status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
                log.error("Licensing call failed status={} code={}", e.getStatusCode().value(), code);
                throw new MomsException(HttpStatus.SERVICE_UNAVAILABLE, "LICENSING_UNAVAILABLE",
                        "Hospital licences cannot be checked right now. Please try again shortly.");
            }
            throw new MomsException(status, code, message);
        } catch (RestClientException | IllegalStateException e) {
            log.error("Licensing service unreachable: {}", e.getClass().getSimpleName());
            throw new MomsException(HttpStatus.SERVICE_UNAVAILABLE, "LICENSING_UNAVAILABLE",
                    "Hospital licences cannot be checked right now. Please try again shortly.");
        }
    }

    private static String actorName() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken t) {
            String n = t.getToken().getClaimAsString("displayName");
            if (n == null || n.isBlank()) n = t.getToken().getClaimAsString("username");
            return n;
        }
        return null;
    }
}

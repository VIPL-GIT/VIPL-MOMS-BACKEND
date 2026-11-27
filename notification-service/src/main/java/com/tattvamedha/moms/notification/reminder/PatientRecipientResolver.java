package com.tattvamedha.moms.notification.reminder;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Patient → the MOMS Patient app accounts linked to that patient (healthcare-consumer-service
 * {@code GET /internal/patients/{id}/app-accounts}, service token). Used to add PUSH and IN_APP recipients to
 * notifications that name a patient. Best effort: if the lookup fails, the notification still goes out on its other
 * channels (SMS/e-mail) and the failure is logged; it never blocks or rolls back the notification.
 */
@Component
public class PatientRecipientResolver {

    private static final Logger log = LoggerFactory.getLogger(PatientRecipientResolver.class);

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    @Autowired
    public PatientRecipientResolver(LoadBalancerClient loadBalancerClient, LoadBalancerRequestFactory requestFactory,
                                    @Value("${moms.security.jwt-secret}") String secret,
                                    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, requestFactory)).build();
        this.tokens = new ServiceTokenIssuer(secret, "notification-service", issuer, List.of("moms-platform"));
    }

    PatientRecipientResolver(RestClient client, ServiceTokenIssuer tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    public List<UUID> appAccounts(UUID tenantId, UUID patientId) {
        if (patientId == null) {
            return List.of();
        }
        try {
            Map<String, List<String>> body = client.get()
                    .uri("http://healthcare-consumer-service/internal/patients/" + patientId + "/app-accounts")
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        if (tenantId != null) h.set("X-Tenant-Id", tenantId.toString());
                    })
                    .retrieve().body(new ParameterizedTypeReference<Map<String, List<String>>>() { });
            List<String> ids = body == null ? null : body.get("userIds");
            return ids == null ? List.of() : ids.stream().map(UUID::fromString).toList();
        } catch (RuntimeException e) {
            log.warn("Patient app accounts unavailable patientId={} cause={}; sending on other channels only",
                    patientId, e.getClass().getSimpleName());
            return List.of();
        }
    }
}

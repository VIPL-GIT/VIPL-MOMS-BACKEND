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
 * Staff alerts → the MOMS Staff / portal user accounts that should receive them (auth-service
 * {@code GET /internal/staff-recipients}, service token). Named staff ({@code staffIds} metadata, for example the
 * doctor of a checked-in patient) and/or everyone holding a permission ({@code audienceAuthority}, for example
 * {@code laboratory.sample.collect}) <b>at the notification's own hospital</b> - the hospital always comes from the
 * notification, never from metadata, so an alert cannot reach another hospital. Best effort like the patient lookup:
 * a failure is logged and never blocks the notification.
 */
@Component
public class StaffRecipientResolver {

    private static final Logger log = LoggerFactory.getLogger(StaffRecipientResolver.class);

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    @Autowired
    public StaffRecipientResolver(LoadBalancerClient loadBalancerClient, LoadBalancerRequestFactory requestFactory,
                                    @Value("${moms.security.jwt-secret}") String secret,
                                    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, requestFactory)).build();
        this.tokens = new ServiceTokenIssuer(secret, "notification-service", issuer, List.of("moms-platform"));
    }

    StaffRecipientResolver(RestClient client, ServiceTokenIssuer tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    public List<UUID> users(UUID tenantId, UUID hospitalId, List<UUID> staffIds, String authority) {
        boolean hasAuthority = authority != null && !authority.isBlank();
        // Without a hospital only an organisation-wide permission audience is allowed (for example the
        // organisation administrators who receive subscription and licence messages).
        if (tenantId == null || (hospitalId == null && !hasAuthority)
                || ((staffIds == null || staffIds.isEmpty()) && !hasAuthority)) {
            return List.of();
        }
        try {
            Map<String, List<String>> body = client.get()
                    .uri(u -> {
                        var b = u.scheme("http").host("auth-service").path("/internal/staff-recipients")
                                .queryParam("tenantId", tenantId);
                        if (hospitalId != null) b.queryParam("hospitalId", hospitalId);
                        if (staffIds != null && hospitalId != null) staffIds.forEach(id -> b.queryParam("staffIds", id));
                        if (authority != null && !authority.isBlank()) b.queryParam("authority", authority);
                        return b.build();
                    })
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        h.set("X-Tenant-Id", tenantId.toString());
                        if (hospitalId != null) h.set("X-Hospital-Id", hospitalId.toString());
                    })
                    .retrieve().body(new ParameterizedTypeReference<Map<String, List<String>>>() { });
            List<String> ids = body == null ? null : body.get("userIds");
            return ids == null ? List.of() : ids.stream().map(UUID::fromString).toList();
        } catch (RuntimeException e) {
            log.warn("Staff recipients unavailable hospitalId={} authority={} cause={}", hospitalId, authority,
                    e.getClass().getSimpleName());
            return List.of();
        }
    }
}

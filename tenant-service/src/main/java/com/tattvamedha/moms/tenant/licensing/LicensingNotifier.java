package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

/**
 * Subscription and licence messages to the organisation (notification type SUBSCRIPTION_NOTICE): email and SMS to the
 * organisation's registered email/mobile and primary contacts, and in-app + push to its administrators (users holding
 * {@code tenant.subscription.read}). Sent after the change is committed; a failure is logged and never undoes the
 * change. The same event is sent once (idempotency key).
 */
@Component
public class LicensingNotifier {

    private static final Logger log = LoggerFactory.getLogger(LicensingNotifier.class);

    private final JdbcTemplate jdbc;
    private final RestClient client;
    private final ServiceTokenIssuer tokens;
    private final boolean enabled;

    public LicensingNotifier(JdbcTemplate jdbc, ObjectProvider<LoadBalancerClient> loadBalancer,
                             ObjectProvider<LoadBalancerRequestFactory> requests,
                             @Value("${moms.security.jwt-secret}") String secret,
                             @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                             @Value("${moms.licensing.notifications.enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(4));
        RestClient.Builder b = RestClient.builder().requestFactory(factory);
        LoadBalancerClient lb = loadBalancer.getIfAvailable();
        LoadBalancerRequestFactory rf = requests.getIfAvailable();
        if (lb != null && rf != null) b.requestInterceptor(new LoadBalancerInterceptor(lb, rf));
        this.client = b.build();
        this.tokens = new ServiceTokenIssuer(secret, "tenant-service", issuer, List.of("moms-platform", "notification-service"));
        this.enabled = enabled;
    }

    /** Sends after the current transaction commits. {@code key} makes the message unique (for example the event id). */
    public void notifyOrganisation(UUID tenantId, String key, String title, String message) {
        if (!enabled) return;
        Runnable send = () -> send(tenantId, key, title, message);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    private void send(UUID tenantId, String key, String title, String message) {
        try {
            List<Map<String, Object>> recipients = new ArrayList<>();
            for (String email : contacts(tenantId, "email")) recipients.add(Map.of("channel", "EMAIL", "destination", email));
            for (String mobile : contacts(tenantId, "mobile")) recipients.add(Map.of("channel", "SMS", "destination", mobile));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("idempotencyKey", "licensing-" + key);
            body.put("tenantId", tenantId);
            body.put("type", "SUBSCRIPTION_NOTICE");
            body.put("priority", "HIGH");
            body.put("bypassPreferences", false);
            body.put("commonVariables", Map.of("title", title, "message", message));
            // In-app and push to the organisation's administrators (organisation-wide audience).
            body.put("metadata", Map.of("audienceAuthority", "tenant.subscription.read"));
            body.put("recipients", recipients);
            client.post().uri("http://notification-service/api/notifications/v1/notifications")
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        h.set("X-Tenant-Id", tenantId.toString());
                        h.set("Idempotency-Key", "licensing-" + key);
                    })
                    .body(body).retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("Licensing notice not sent tenantId={} key={} cause={}", tenantId, key, e.getClass().getSimpleName());
        }
    }

    private Set<String> contacts(UUID tenantId, String kind) {
        Set<String> out = new LinkedHashSet<>();
        String col = "email".equals(kind) ? "email" : "mobile";
        jdbc.queryForList("SELECT " + col + " FROM tenants WHERE id = ? AND " + col + " IS NOT NULL", String.class, tenantId)
                .stream().filter(s -> !s.isBlank()).forEach(s -> out.add(s.trim()));
        jdbc.queryForList("SELECT " + col + " FROM tenant_contacts WHERE tenant_id = ? AND active AND primary_contact AND " + col
                + " IS NOT NULL", String.class, tenantId).stream().filter(s -> !s.isBlank()).forEach(s -> out.add(s.trim()));
        return out;
    }
}

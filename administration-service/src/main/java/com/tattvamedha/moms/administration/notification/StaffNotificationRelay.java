package com.tattvamedha.moms.administration.notification;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends queued staff notifications to notification-service. Failures are retried with exponential back-off
 * (10 s doubling, at most 30 min apart) and given up after {@code max-attempts}; a 409 means notification-service
 * already has the message (idempotency key) and counts as sent. Safe with several instances: rows are claimed
 * with FOR UPDATE SKIP LOCKED.
 */
@Component
public class StaffNotificationRelay {

    private static final Logger log = LoggerFactory.getLogger(StaffNotificationRelay.class);

    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final int maxAttempts;
    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    public StaffNotificationRelay(JdbcTemplate jdbc,
                                  @Value("${moms.services.notification.enabled:true}") boolean enabled,
                                  @Value("${moms.services.notification.base-url:http://localhost:8098}") String baseUrl,
                                  @Value("${moms.services.notification.max-attempts:12}") int maxAttempts,
                                  @Value("${moms.security.jwt-secret}") String secret,
                                  @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer) {
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.maxAttempts = maxAttempts;
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build();
        this.tokens = new ServiceTokenIssuer(secret, "administration-service", issuer,
                List.of("notification-service", "moms-platform"));
    }

    @Scheduled(fixedDelayString = "${moms.services.notification.relay-interval-ms:5000}",
            initialDelayString = "${moms.services.notification.relay-initial-delay-ms:5000}")
    public void relay() {
        if (!enabled) {
            return;
        }
        relayBatch(20);
    }

    /** Sends up to {@code limit} due messages; returns how many were sent. */
    public int relayBatch(int limit) {
        List<Map<String, Object>> due = jdbc.queryForList("""
                UPDATE administration_notification_outbox SET next_attempt_at = NOW() + INTERVAL '2 minutes'
                WHERE id IN (SELECT id FROM administration_notification_outbox
                             WHERE status = 'PENDING' AND next_attempt_at <= NOW()
                             ORDER BY next_attempt_at LIMIT ? FOR UPDATE SKIP LOCKED)
                RETURNING id, idempotency_key, payload, attempts""", limit);
        int sent = 0;
        for (Map<String, Object> row : due) {
            UUID id = (UUID) row.get("id");
            int attempts = ((Number) row.get("attempts")).intValue() + 1;
            try {
                client.post().uri("/api/notifications/v1/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body((String) row.get("payload"))
                        .retrieve()
                        .toBodilessEntity();
                markSent(id, attempts);
                sent++;
            } catch (RestClientResponseException ex) {
                if (ex.getStatusCode().value() == 409) {
                    markSent(id, attempts);
                    sent++;
                } else {
                    retry(id, attempts, "HTTP " + ex.getStatusCode().value());
                }
            } catch (RuntimeException ex) {
                retry(id, attempts, ex.getClass().getSimpleName());
            }
        }
        return sent;
    }

    private void markSent(UUID id, int attempts) {
        jdbc.update("UPDATE administration_notification_outbox SET status = 'SENT', attempts = ?, sent_at = NOW(), "
                + "last_error = NULL WHERE id = ?", attempts, id);
    }

    private void retry(UUID id, int attempts, String error) {
        boolean giveUp = attempts >= maxAttempts;
        long delaySeconds = Math.min(1800, 10L << Math.min(attempts - 1, 10));
        jdbc.update("UPDATE administration_notification_outbox SET status = ?, attempts = ?, last_error = ?, "
                + "next_attempt_at = NOW() + make_interval(secs => ?) WHERE id = ?",
                giveUp ? "FAILED" : "PENDING", attempts, error, (double) delaySeconds, id);
        if (giveUp) {
            log.error("Staff notification given up after {} attempts id={} lastError={}", attempts, id, error);
        } else {
            log.warn("Staff notification not delivered (attempt {}), retrying in {}s id={} error={}", attempts,
                    delaySeconds, id, error);
        }
    }
}

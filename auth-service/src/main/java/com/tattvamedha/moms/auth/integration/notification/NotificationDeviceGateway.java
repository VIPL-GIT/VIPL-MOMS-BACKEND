package com.tattvamedha.moms.auth.integration.notification;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

/**
 * Stops push notifications to devices whose sign-in session was revoked: "log out all devices", "log out other
 * devices", a single session ended, an account disabled or deleted. Runs after the session change commits and is best
 * effort. If notification-service is down, the sessions are still revoked (the security decision never depends on it).
 * The devices then stop when FCM reports their tokens dead or the app signs out. Push text is generic either way.
 */
@Component
public class NotificationDeviceGateway {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeviceGateway.class);

    private final RestClient client;
    private final InternalServiceTokenService tokens;

    public NotificationDeviceGateway(RestClient.Builder builder, InternalServiceTokenService tokens,
                                     @Value("${moms.services.notification.base-url:http://localhost:8098}") String baseUrl) {
        this.client = builder.baseUrl(baseUrl).build();
        this.tokens = tokens;
    }

    /** {@code session}: only that session's devices; {@code exceptSession}: all but that one; neither: all. */
    public void revokeAfterCommit(UUID userId, UUID session, UUID exceptSession, String reason) {
        Runnable call = () -> revoke(userId, session, exceptSession, reason);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    call.run();
                }
            });
        } else {
            call.run();
        }
    }

    void revoke(UUID userId, UUID session, UUID exceptSession, String reason) {
        try {
            client.post()
                    .uri(u -> {
                        u.path("/internal/notifications/users/{userId}/devices/revoke").queryParam("reason", reason);
                        if (session != null) u.queryParam("session", session);
                        if (exceptSession != null) u.queryParam("exceptSession", exceptSession);
                        return u.build(userId);
                    })
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.internalToken())
                    .retrieve().toBodilessEntity();
            log.info("Push devices revoked userId={} session={} exceptSession={} reason={}", userId, session, exceptSession, reason);
        } catch (RuntimeException e) {
            log.warn("Push device revocation not confirmed userId={} cause={}", userId, e.getClass().getSimpleName());
        }
    }
}

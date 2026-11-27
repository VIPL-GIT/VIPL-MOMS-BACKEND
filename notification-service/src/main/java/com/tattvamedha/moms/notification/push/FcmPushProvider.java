package com.tattvamedha.moms.notification.push;

import com.tattvamedha.moms.notification.entity.DeviceToken;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.ProviderUnavailableException;
import com.tattvamedha.moms.notification.provider.NotificationProvider;
import com.tattvamedha.moms.notification.provider.ProviderSendRequest;
import com.tattvamedha.moms.notification.provider.ProviderSendResult;
import com.tattvamedha.moms.notification.repository.DeviceTokenRepository;
import com.tattvamedha.moms.notification.service.DeviceTokenService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * PUSH channel. Sends the delivery to every device of the recipient that may receive it (tenant/hospital scoped,
 * see {@link DeviceTokenRepository#findDeliverable}). Each (delivery, device) is recorded once in
 * {@code notification_push_sends}: a retry sends only to devices that have not received the push yet, so nobody gets
 * the same notification twice. Dead tokens reported by FCM are revoked immediately.
 *
 * <p>Privacy: the push carries only the rendered PUSH template (generic text; templates may only use non-clinical
 * variables, see {@code PushPayloadPolicy}) and a data map with IDs and an allow-listed deep link.
 */
public class FcmPushProvider implements NotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(FcmPushProvider.class);

    private final FcmProperties properties;
    private final FcmClient client;
    private final DeviceTokenRepository tokens;
    private final DeviceTokenService deviceTokens;
    private final JdbcTemplate jdbc;

    public FcmPushProvider(FcmProperties properties, FcmClient client, DeviceTokenRepository tokens,
                           DeviceTokenService deviceTokens, JdbcTemplate jdbc) {
        this.properties = properties;
        this.client = client;
        this.tokens = tokens;
        this.deviceTokens = deviceTokens;
        this.jdbc = jdbc;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.PUSH;
    }

    @Override
    public String providerName() {
        return "FCM";
    }

    @Override
    public ProviderSendResult send(ProviderSendRequest r) {
        if (!properties.isEnabled()) {
            throw new ProviderUnavailableException("PUSH_NOT_CONFIGURED", "Push notifications are not enabled on this server.");
        }
        if (r.recipientUserId() == null) {
            throw new ProviderUnavailableException("NO_ACTIVE_DEVICES", "Push needs a recipient user.");
        }
        List<DeviceToken> devices = tokens.findDeliverable(r.recipientUserId(), r.tenantId(), r.hospitalId());
        if (devices.isEmpty()) {
            throw new ProviderUnavailableException("NO_ACTIVE_DEVICES", "The recipient has no device signed in for notifications.");
        }
        Set<UUID> alreadySent = new HashSet<>(jdbc.queryForList(
                "SELECT device_token_id FROM notification_push_sends WHERE delivery_id = ? AND status = 'SENT'", UUID.class, r.deliveryId()));
        FcmClient.PushMessage message = message(r);
        int sent = 0, retryable = 0, total = 0;
        String firstMessageId = null;
        for (DeviceToken d : devices) {
            if (alreadySent.contains(d.getId())) {
                sent++;
                total++;
                continue;
            }
            total++;
            FcmClient.Result result = client.send(d.getToken(), message);
            switch (result.outcome()) {
                case SENT -> {
                    sent++;
                    if (firstMessageId == null) firstMessageId = result.messageId();
                    record(r.deliveryId(), d.getId(), "SENT", result.messageId(), null);
                }
                case INVALID_TOKEN -> {
                    record(r.deliveryId(), d.getId(), "INVALID_TOKEN", null, result.errorCode());
                    deviceTokens.markInvalid(d.getId(), result.errorCode());
                }
                case RETRYABLE -> {
                    retryable++;
                    record(r.deliveryId(), d.getId(), "FAILED", null, result.errorCode());
                }
                case AUTH_FAILED -> throw new ProviderUnavailableException("FCM_AUTH_FAILED",
                        "Google rejected the push credentials. Check or rotate the service-account key.");
                default -> record(r.deliveryId(), d.getId(), "FAILED", null, result.errorCode());
            }
        }
        log.info("Push delivery deliveryId={} devices={} sent={} retryable={}", r.deliveryId(), total, sent, retryable);
        if (sent > 0) {
            return new ProviderSendResult("FCM", firstMessageId == null ? "fcm:" + r.deliveryId() : firstMessageId,
                    sent == total ? "SENT" : "PARTIAL_" + sent + "_OF_" + total);
        }
        if (retryable > 0) {
            // Retried later by the dispatcher; devices that already received it are skipped.
            throw new ProviderUnavailableException("FCM_UNAVAILABLE", "Firebase did not accept the push yet; it will be retried.");
        }
        throw new ProviderUnavailableException("NO_DELIVERABLE_DEVICES", "None of the recipient's devices could receive the push.");
    }

    private void record(UUID deliveryId, UUID deviceId, String status, String messageId, String error) {
        jdbc.update("""
                INSERT INTO notification_push_sends (id, delivery_id, device_token_id, status, fcm_message_id, error_code, attempted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (delivery_id, device_token_id) DO UPDATE SET status = EXCLUDED.status,
                    fcm_message_id = EXCLUDED.fcm_message_id, error_code = EXCLUDED.error_code, attempted_at = EXCLUDED.attempted_at
                WHERE notification_push_sends.status <> 'SENT'""",
                UUID.randomUUID(), deliveryId, deviceId, status, messageId, error == null ? null : error.substring(0, Math.min(60, error.length())),
                Timestamp.from(Instant.now()));
    }

    FcmClient.PushMessage message(ProviderSendRequest r) {
        String type = r.notificationType() == null ? "GENERAL" : r.notificationType();
        Map<String, String> data = new LinkedHashMap<>();
        if (r.notificationId() != null) data.put("notificationId", r.notificationId().toString());
        data.put("type", type);
        String deepLink = deepLink(r.metadata());
        if (deepLink != null) data.put("deepLink", deepLink);
        boolean high = "HIGH".equals(r.priority()) || "CRITICAL".equals(r.priority()) || "EMERGENCY_ALERT".equals(type);
        return new FcmClient.PushMessage(
                clip(r.subject() == null || r.subject().isBlank() ? "MOMS" : r.subject(), 100),
                clip(r.body(), 240), data,
                properties.getAndroidChannels().getOrDefault(type, properties.getDefaultAndroidChannel()),
                properties.getIosSounds().getOrDefault(type, properties.getDefaultIosSound()),
                high, deepLink != null && deepLink.startsWith("/") ? deepLink : null);
    }

    /** Only allow-listed deep links (app schemes or a relative portal path); anything else is dropped. */
    String deepLink(Map<String, Object> metadata) {
        if (metadata == null || !(metadata.get("deepLink") instanceof String link) || link.isBlank() || link.length() > 300) {
            return null;
        }
        for (String prefix : properties.getDeepLinkPrefixes().split(",")) {
            String p = prefix.trim();
            if (!p.isEmpty() && link.startsWith(p) && !link.startsWith("//")) {
                return link;
            }
        }
        return null;
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}

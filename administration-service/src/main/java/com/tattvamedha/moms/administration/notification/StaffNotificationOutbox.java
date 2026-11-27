package com.tattvamedha.moms.administration.notification;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Queues MOMS Staff notifications in the caller's transaction (same request format as the platform
 * NotificationPublisher). Recipients are resolved by notification-service through auth-service, always inside
 * the given hospital. Variables carry dates and decisions only - never leave reasons or other personal details.
 */
@Component
public class StaffNotificationOutbox {

    private static final Logger log = LoggerFactory.getLogger(StaffNotificationOutbox.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;

    public StaffNotificationOutbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void toStaff(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, List<UUID> staffIds,
                        String audienceAuthority, String deepLink, Map<String, Object> variables,
                        String aggregateType, UUID aggregateId) {
        if (hospitalId == null || ((staffIds == null || staffIds.isEmpty()) && audienceAuthority == null)) {
            log.debug("Notification {} skipped: no hospital or recipients key={}", type, idempotencyKey);
            return;
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        if (staffIds != null && !staffIds.isEmpty()) {
            List<String> ids = new ArrayList<>();
            staffIds.forEach(id -> ids.add(id.toString()));
            metadata.put("staffIds", ids);
        }
        if (audienceAuthority != null) {
            metadata.put("audienceAuthority", audienceAuthority);
        }
        if (deepLink != null) {
            metadata.put("deepLink", deepLink);
        }
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("idempotencyKey", idempotencyKey);
        request.put("tenantId", tenantId);
        request.put("hospitalId", hospitalId);
        request.put("externalReference", aggregateType + ":" + aggregateId);
        request.put("type", type);
        request.put("commonVariables", variables == null ? Map.of() : variables);
        request.put("bypassPreferences", false);
        request.put("recipients", List.of());
        request.put("metadata", metadata);
        int inserted = jdbc.update("INSERT INTO administration_notification_outbox (id, idempotency_key, payload) "
                + "VALUES (?, ?, ?) ON CONFLICT (idempotency_key) DO NOTHING",
                UUID.randomUUID(), idempotencyKey, JSON.writeValueAsString(request));
        log.info("Staff notification queued type={} key={} new={}", type, idempotencyKey, inserted == 1);
    }
}

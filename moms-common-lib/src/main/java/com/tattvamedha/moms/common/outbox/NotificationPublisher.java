package com.tattvamedha.moms.common.outbox;

import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Queues patient/staff notifications for notification-service through the outbox. A notification provider outage
 * therefore never rolls back or blocks the clinical transaction (e.g. booking still succeeds; the SMS is retried).
 * Variables must contain only what the template needs - never clinical details.
 */
public class NotificationPublisher {

    private final OutboxService outbox;

    public NotificationPublisher(OutboxService outbox) {
        this.outbox = outbox;
    }

    public void send(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, String mobile, String email,
                     Map<String, Object> variables, String aggregateType, UUID aggregateId) {
        send(tenantId, hospitalId, type, idempotencyKey, mobile, email, variables, Map.of(), aggregateType, aggregateId);
    }

    /**
     * With routing metadata for notification-service: {@code patientId} (push and in-app to the patient's linked app
     * accounts), {@code appointmentAt} (ISO instant; drives the hospital's reminder schedule), {@code deepLink}.
     * Metadata is never shown to the recipient.
     */
    public void send(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, String mobile, String email,
                     Map<String, Object> variables, Map<String, Object> metadata, String aggregateType, UUID aggregateId) {
        List<Map<String, Object>> recipients = new ArrayList<>();
        if (mobile != null && !mobile.isBlank()) {
            recipients.add(Map.of("channel", "SMS", "destination", mobile));
        }
        if (email != null && !email.isBlank()) {
            recipients.add(Map.of("channel", "EMAIL", "destination", email));
        }
        boolean routedByMetadata = metadata != null
                && (metadata.get("patientId") != null || metadata.get("staffIds") != null || metadata.get("audienceAuthority") != null);
        if (recipients.isEmpty() && !routedByMetadata) {
            return; // nothing to deliver to; not an error
        }
        // LinkedHashMap, not Map.of: tenant or hospital may legitimately be null (Map.of would throw).
        Map<String, Object> request = new java.util.LinkedHashMap<>();
        request.put("idempotencyKey", idempotencyKey);
        request.put("tenantId", tenantId);
        request.put("hospitalId", hospitalId);
        request.put("externalReference", aggregateType + ":" + aggregateId);
        request.put("type", type);
        request.put("commonVariables", variables);
        request.put("bypassPreferences", false);
        request.put("recipients", recipients);
        if (metadata != null && !metadata.isEmpty()) {
            request.put("metadata", metadata);
        }
        outbox.enqueue(new OutboxMessage("NOTIFICATION_" + type, aggregateType, aggregateId, "notification-service",
                "/api/notifications/v1/notifications", tenantId, hospitalId, "notify:" + idempotencyKey, request));
    }

    /**
     * A MOMS Patient app alert (push + in-app to the accounts linked to the patient). No SMS or e-mail and no
     * clinical details: the templates say only that something new is available, and the deep link opens it.
     */
    public void toPatient(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, UUID patientId,
                          String deepLink, Map<String, Object> variables, String aggregateType, UUID aggregateId) {
        if (patientId == null) {
            return;
        }
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        metadata.put("patientId", patientId.toString());
        if (deepLink != null) metadata.put("deepLink", deepLink);
        send(tenantId, hospitalId, type, idempotencyKey, null, null, variables == null ? Map.of() : variables, metadata,
                aggregateType, aggregateId);
    }

    /**
     * A MOMS Staff / portal alert to named staff and/or everyone holding {@code audienceAuthority} at this hospital.
     * notification-service resolves the accounts through auth-service, always within {@code hospitalId}.
     */
    public void toStaff(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, List<UUID> staffIds,
                        String audienceAuthority, String deepLink, String aggregateType, UUID aggregateId) {
        toStaff(tenantId, hospitalId, type, idempotencyKey, staffIds, audienceAuthority, deepLink, Map.of(),
                aggregateType, aggregateId);
    }

    /** As above, with template variables (operational values only, never clinical details). */
    public void toStaff(UUID tenantId, UUID hospitalId, String type, String idempotencyKey, List<UUID> staffIds,
                        String audienceAuthority, String deepLink, Map<String, Object> variables,
                        String aggregateType, UUID aggregateId) {
        if (hospitalId == null || ((staffIds == null || staffIds.isEmpty()) && audienceAuthority == null)) {
            return;
        }
        Map<String, Object> metadata = new java.util.LinkedHashMap<>();
        if (staffIds != null && !staffIds.isEmpty()) {
            metadata.put("staffIds", staffIds.stream().filter(java.util.Objects::nonNull).map(UUID::toString).toList());
        }
        if (audienceAuthority != null) metadata.put("audienceAuthority", audienceAuthority);
        if (deepLink != null) metadata.put("deepLink", deepLink);
        send(tenantId, hospitalId, type, idempotencyKey, null, null, variables == null ? Map.of() : variables, metadata,
                aggregateType, aggregateId);
    }
}

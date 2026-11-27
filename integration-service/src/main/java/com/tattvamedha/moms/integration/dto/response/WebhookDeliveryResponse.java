package com.tattvamedha.moms.integration.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.integration.entity.enums.DeliveryStatus;

/** API representation of Webhook delivery. */
public record WebhookDeliveryResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID subscriptionId,
        UUID eventId,
        String eventType,
        String payload,
        DeliveryStatus status,
        Integer attempts,
        Instant nextAttemptAt,
        Integer lastResponseCode,
        String lastError,
        Instant deliveredAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

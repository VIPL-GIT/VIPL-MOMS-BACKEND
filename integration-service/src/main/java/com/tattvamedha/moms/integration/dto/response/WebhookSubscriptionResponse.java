package com.tattvamedha.moms.integration.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;

/** API representation of Webhook subscription. */
public record WebhookSubscriptionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String name,
        String targetUrl,
        String eventTypes,
        String secretCiphertext,
        IntegrationStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

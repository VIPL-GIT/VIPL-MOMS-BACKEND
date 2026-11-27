package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;

public record ProviderStatusWebhookRequest(
        @NotBlank @Size(max = 250) String providerMessageId,
        @NotNull DeliveryStatus status,
        @Size(max = 100) String failureCode,
        @Size(max = 1000) String failureMessage,
        Instant occurredAt,
        Map<String, Object> metadata) {
}

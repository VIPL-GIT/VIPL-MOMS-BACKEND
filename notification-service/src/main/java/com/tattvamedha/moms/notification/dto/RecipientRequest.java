package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;

public record RecipientRequest(
        UUID userId,
        @NotNull NotificationChannel channel,
        @NotBlank @Size(max = 320) String destination,
        @Size(max = 20) String locale,
        Map<String, Object> variables,
        Map<String, Object> metadata) {
}

package com.tattvamedha.moms.integration.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;

/** API representation of External system. */
public record ExternalSystemResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        SystemType systemType,
        String baseUrl,
        String credentialSecretName,
        String notes,
        IntegrationStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

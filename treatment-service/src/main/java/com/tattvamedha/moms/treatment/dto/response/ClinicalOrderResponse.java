package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;

/** API representation of Clinical order. */
public record ClinicalOrderResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String orderNumber,
        UUID encounterId,
        UUID patientId,
        OrderType orderType,
        UUID serviceId,
        String serviceCode,
        String serviceName,
        OrderPriority priority,
        OrderStatus status,
        String clinicalNotes,
        UUID orderedBy,
        Instant orderedAt,
        Instant completedAt,
        String resultSummary,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID problemId,
        String orderedByName,
        String duplicateReason) {
}

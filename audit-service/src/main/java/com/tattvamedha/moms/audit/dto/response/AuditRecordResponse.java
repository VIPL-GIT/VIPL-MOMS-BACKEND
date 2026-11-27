package com.tattvamedha.moms.audit.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;

/** API representation of Audit record. */
public record AuditRecordResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID eventId,
        String sourceService,
        AuditCategory category,
        String action,
        String entityType,
        UUID entityId,
        UUID patientId,
        UUID actorId,
        String actorName,
        String description,
        String traceId,
        Instant occurredAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

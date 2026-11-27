package com.tattvamedha.moms.records.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;

/** API representation of Clinical alert. */
public record ClinicalAlertResponse(
        UUID id,
        UUID tenantId,
        UUID patientId,
        AlertType alertType,
        String message,
        Severity severity,
        LocalDate validUntil,
        RecordStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

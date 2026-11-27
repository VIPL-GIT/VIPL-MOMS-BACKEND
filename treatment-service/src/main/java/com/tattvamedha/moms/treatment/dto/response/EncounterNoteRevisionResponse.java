package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Note revision. */
public record EncounterNoteRevisionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID encounterId,
        String fieldName,
        String previousText,
        String newText,
        boolean amendment,
        String reason,
        UUID revisedBy,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

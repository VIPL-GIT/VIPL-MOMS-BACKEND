package com.tattvamedha.moms.records.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.DocumentSource;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;

/** API representation of Clinical document. */
public record ClinicalDocumentResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID patientId,
        UUID encounterId,
        DocumentType documentType,
        DocumentSource source,
        String title,
        LocalDate documentDate,
        String externalFacility,
        String storageKey,
        String contentType,
        Long sizeBytes,
        String sha256,
        Integer versionNumber,
        UUID supersedesId,
        boolean confidential,
        RecordStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

package com.tattvamedha.moms.records.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.DocumentSource;
import com.tattvamedha.moms.records.entity.enums.DocumentType;

/** Create / update payload for Clinical document. Scope (tenant, hospital) is never accepted from the client. */
public record ClinicalDocumentRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        UUID encounterId,
        @NotNull(message = "Document type is required") DocumentType documentType,
        @NotNull(message = "Source is required") DocumentSource source,
        @NotBlank(message = "Title is required") @Size(max = 250, message = "Title must be at most 250 characters") String title,
        @NotNull(message = "Document date is required") @PastOrPresent(message = "Document date cannot be in the future") LocalDate documentDate,
        @Size(max = 250, message = "External facility must be at most 250 characters") String externalFacility,
        @Size(max = 500, message = "Storage key must be at most 500 characters") String storageKey,
        @Size(max = 100, message = "Content type must be at most 100 characters") @Pattern(regexp = "^(application/pdf|image/(png|jpeg|webp)|text/plain|application/dicom)$", message = "Only PDF, PNG, JPEG, plain text or DICOM documents are accepted") String contentType,
        @Min(value = 1, message = "Size bytes must be at least 1") @Max(value = 52428800, message = "Size bytes must be at most 52428800") Long sizeBytes,
        @Size(max = 64, message = "Sha256 must be at most 64 characters") @Pattern(regexp = "^[a-f0-9]{64}$", message = "Checksum must be a SHA-256 hex digest") String sha256,
        Boolean confidential,
        /** A file uploaded to the central store (category PATIENT_DOCUMENT, for this patient). Fills the storage fields. */
        UUID fileId) {
}

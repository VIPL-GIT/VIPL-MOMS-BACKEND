package com.tattvamedha.moms.consumer.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;

/** Create / update payload for Patient consent. Scope (tenant, hospital) is never accepted from the client. */
public record PatientConsentRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @NotNull(message = "Consent type is required") ConsentType consentType,
        @NotBlank(message = "Granted by name is required") @Size(max = 150, message = "Granted by name must be at most 150 characters") String grantedByName,
        Relationship grantedByRelationship,
        @NotBlank(message = "Purpose is required") @Size(max = 500, message = "Purpose must be at most 500 characters") String purpose,
        @FutureOrPresent(message = "Valid until cannot be in the past") LocalDate validUntil,
        @Size(max = 300, message = "Document reference must be at most 300 characters") String documentReference) {
}

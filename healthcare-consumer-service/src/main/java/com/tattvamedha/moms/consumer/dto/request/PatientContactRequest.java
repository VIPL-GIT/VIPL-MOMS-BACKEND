package com.tattvamedha.moms.consumer.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.ContactType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;

/** Create / update payload for Patient contact. Scope (tenant, hospital) is never accepted from the client. */
public record PatientContactRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @NotNull(message = "Contact type is required") ContactType contactType,
        @NotBlank(message = "Full name is required") @Size(max = 150, message = "Full name must be at most 150 characters") String fullName,
        @NotNull(message = "Relationship is required") Relationship relationship,
        @NotBlank(message = "Mobile is required") @Size(max = 10, message = "Mobile must be at most 10 characters") @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit Indian mobile number") String mobile,
        @Size(max = 200, message = "Email must be at most 200 characters") @Email(message = "Enter a valid email address") String email,
        @Size(max = 300, message = "Address must be at most 300 characters") String address,
        Boolean legalGuardian,
        Boolean primaryContact) {
}

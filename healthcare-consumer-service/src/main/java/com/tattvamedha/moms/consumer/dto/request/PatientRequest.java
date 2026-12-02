package com.tattvamedha.moms.consumer.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.IdentityDocumentType;
import com.tattvamedha.moms.consumer.entity.enums.MaritalStatus;

/** Create / update payload for Patient. Scope (tenant, hospital) is never accepted from the client. */
public record PatientRequest(
        @NotBlank(message = "First name is required") @Size(max = 80, message = "First name must be at most 80 characters") String firstName,
        @Size(max = 80, message = "Middle name must be at most 80 characters") String middleName,
        @Size(max = 80, message = "Last name must be at most 80 characters") String lastName,
        @NotNull(message = "Gender is required") Gender gender,
        @PastOrPresent(message = "Date of birth cannot be in the future") LocalDate dateOfBirth,
        Boolean dateOfBirthEstimated,
        BloodGroup bloodGroup,
        MaritalStatus maritalStatus,
        @Size(max = 10, message = "Mobile must be at most 10 characters") @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit Indian mobile number") String mobile,
        @Size(max = 10, message = "Alternate mobile must be at most 10 characters") @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit Indian mobile number") String alternateMobile,
        @Size(max = 200, message = "Email must be at most 200 characters") @Email(message = "Enter a valid email address") String email,
        @Size(max = 17, message = "ABHA number must be at most 17 characters") @Pattern(regexp = "^[0-9]{2}-?[0-9]{4}-?[0-9]{4}-?[0-9]{4}$", message = "ABHA number must be 14 digits (12-3456-7890-1234)") String abhaNumber,
        @Size(max = 100, message = "Abha address must be at most 100 characters") String abhaAddress,
        IdentityDocumentType identityDocumentType,
        @Size(max = 4, message = "Identity document last4 must be at most 4 characters") @Pattern(regexp = "^[A-Za-z0-9]{4}$", message = "Provide only the last 4 characters") String identityDocumentLast4,
        @Size(max = 250, message = "Address line1 must be at most 250 characters") String addressLine1,
        @Size(max = 250, message = "Address line2 must be at most 250 characters") String addressLine2,
        @Size(max = 100, message = "City must be at most 100 characters") String city,
        @Size(max = 100, message = "District must be at most 100 characters") String district,
        @Size(max = 100, message = "State must be at most 100 characters") String state,
        @Size(max = 6, message = "Postal code must be at most 6 characters") @Pattern(regexp = "^[1-9][0-9]{5}$", message = "Enter a valid 6-digit PIN code") String postalCode,
        @Size(max = 60, message = "Country must be at most 60 characters") String country,
        @Size(max = 40, message = "Preferred language must be at most 40 characters") String preferredLanguage,
        @Size(max = 100, message = "Occupation must be at most 100 characters") String occupation,
        Boolean confidential) {
}

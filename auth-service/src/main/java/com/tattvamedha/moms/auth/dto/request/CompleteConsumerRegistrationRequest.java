package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Completes healthcare-consumer self-registration after one contact has been
 * verified by OTP. The verified registration contact is taken from the
 * registration challenge; only the alternate contact must be supplied.
 */
public record CompleteConsumerRegistrationRequest(
        @NotBlank String registrationToken,
        @NotBlank @Size(min = 4, max = 100) String username,
        @NotBlank @Size(max = 100) String firstName,
        @Size(max = 100) String middleName,
        @NotBlank @Size(max = 100) String lastName,
        @NotNull @Past LocalDate dateOfBirth,
        @NotNull Gender gender,
        @Pattern(regexp = "^[+]?[0-9]{8,15}$") String mobileNumber,
        @Email @Size(max = 200) String email,
        @NotBlank @Size(max = 20) String preferredLanguage,
        @NotBlank @Size(max = 60) String timezone,
        @NotBlank @Size(min = 12, max = 128) String password,
        @NotBlank @Size(min = 12, max = 128) String confirmPassword,
        boolean acceptedTerms,
        @NotBlank @Size(max = 50) String termsVersion,
        boolean acceptedPrivacyPolicy,
        @NotBlank @Size(max = 50) String privacyPolicyVersion) { }

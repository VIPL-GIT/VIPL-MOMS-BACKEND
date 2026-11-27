package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** Verifies a pending email or mobile contact-verification challenge. */
public record VerifyContactVerificationOtpRequest(
        @NotNull UUID challengeId,
        @NotBlank @Pattern(regexp = "^[0-9]{4,8}$") String otp) { }

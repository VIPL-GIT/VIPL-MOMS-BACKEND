package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public record VerifyConsumerRegistrationOtpRequest(
        @NotNull UUID challengeId,
        @NotBlank @Pattern(regexp = "^[0-9]{6}$") String otp) { }

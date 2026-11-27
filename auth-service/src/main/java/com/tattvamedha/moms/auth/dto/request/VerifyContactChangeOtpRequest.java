package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record VerifyContactChangeOtpRequest(@NotNull UUID challengeId, @NotBlank String otp) { }

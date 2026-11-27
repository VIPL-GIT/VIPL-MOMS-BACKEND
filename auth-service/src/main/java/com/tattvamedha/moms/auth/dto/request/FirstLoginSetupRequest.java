package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Completes staff/administrator first login after OTP verification.
 *
 * <p>The setup token is the one-time token returned by {@code POST /api/v1/auth/otp/verify}.
 * Password strength and history rules are enforced by the password service.</p>
 */
public record FirstLoginSetupRequest(
        @NotBlank @Size(max = 512) String setupToken,
        @NotBlank @Size(min = 12, max = 128) String password,
        @NotBlank @Size(max = 128) String confirmPassword) { }

package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.time.Instant;
import java.util.UUID;

/**
 * Result of OTP verification.
 *
 * <p>Either the login is complete ({@code tokens} is present and {@code nextStep} is
 * {@code AUTHENTICATED}), or a staff/administrator account must choose its password first
 * ({@code firstLoginSetupRequired} is true, {@code nextStep} is {@code SET_PASSWORD} and the
 * short-lived one-time {@code setupToken} must be posted to {@code setupEndpoint}).</p>
 */
public record AuthenticationResultResponse(
        UUID userId,
        UserType userType,
        boolean firstLoginSetupRequired,
        String setupToken,
        Instant setupTokenExpiresAt,
        TokenResponse tokens,
        String nextStep,
        String setupEndpoint) { }

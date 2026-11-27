package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Administrator assigns a password. By default the user must change it at next sign-in
 * and all of the user's sessions are signed out.
 */
public record AdminSetPasswordRequest(
        @NotBlank @Size(max = 128) String newPassword,
        @NotBlank @Size(max = 128) String confirmPassword,
        Boolean requireChangeOnNextLogin,
        Boolean revokeAllSessions,
        @NotBlank @Size(max = 500) String reason) {

    public boolean changeRequired() { return requireChangeOnNextLogin == null || requireChangeOnNextLogin; }

    public boolean signOutEverywhere() { return revokeAllSessions == null || revokeAllSessions; }
}

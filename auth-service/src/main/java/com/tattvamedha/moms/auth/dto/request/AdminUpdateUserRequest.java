package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Administrator edit of a user account. Every field is optional: only non-null values change.
 * Email and mobile number are changed through the OTP-verified contact-change flow instead.
 */
public record AdminUpdateUserRequest(
        @Size(min = 3, max = 100) String username,
        @Size(min = 1, max = 200) String displayName,
        UUID primaryDepartmentId,
        Boolean webAccessEnabled,
        Boolean mobileAccessEnabled,
        Boolean otpLoginEnabled,
        Boolean passwordLoginEnabled,
        @NotBlank @Size(max = 500) String reason) { }

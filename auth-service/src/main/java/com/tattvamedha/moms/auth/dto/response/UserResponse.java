package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        UUID personId,
        UUID staffId,
        String username,
        String displayName,
        String email,
        String mobileNumber,
        String profileImageUrl,
        Instant profileImageUpdatedAt,
        UserType userType,
        AccountStatus accountStatus,
        UUID organizationId,
        UUID primaryHospitalId,
        UUID primaryDepartmentId,
        boolean webAccessEnabled,
        boolean mobileAccessEnabled,
        boolean administrationManaged,
        boolean otpLoginEnabled,
        boolean passwordLoginEnabled,
        boolean firstLoginSetupRequired,
        boolean emailVerified,
        boolean mobileVerified,
        boolean primeSuperAdmin,
        Instant emailVerifiedAt,
        Instant mobileVerifiedAt,
        Instant registeredAt,
        Instant lastLoginAt) { }

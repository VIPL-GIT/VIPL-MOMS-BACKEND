package com.tattvamedha.moms.auth.dto.response;

import java.util.UUID;

public record StaffIdentityResponse(
        UUID staffId, UUID authUserId, String displayName,
        String email, String mobileNumber,
        boolean emailVerified, boolean mobileVerified) { }

package com.tattvamedha.moms.administration.integration.auth;

import java.util.UUID;

public record AuthStaffIdentityResponse(
        UUID staffId, UUID authUserId, String displayName,
        String email, String mobileNumber,
        boolean emailVerified, boolean mobileVerified) { }

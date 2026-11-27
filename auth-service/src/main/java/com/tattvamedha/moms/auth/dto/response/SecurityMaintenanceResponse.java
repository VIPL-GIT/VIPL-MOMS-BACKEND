package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;

/** Security maintenance requirements evaluated after authentication (password expiry). */
public record SecurityMaintenanceResponse(
        boolean passwordChangeRequired,
        Instant passwordExpiresAt,
        long passwordExpiryDays,
        Instant checkedAt) { }

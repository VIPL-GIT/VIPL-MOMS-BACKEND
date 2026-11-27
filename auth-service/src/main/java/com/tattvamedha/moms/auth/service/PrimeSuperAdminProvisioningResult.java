package com.tattvamedha.moms.auth.service;

import java.util.UUID;

/** Result of the idempotent prime-super-admin startup check. */
public record PrimeSuperAdminProvisioningResult(
        UUID userId,
        String username,
        boolean created) { }

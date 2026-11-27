package com.tattvamedha.moms.administration.integration.auth;

import java.util.UUID;

public record AuthStaffProvisioningResponse(
        UUID authUserId,
        String status,
        String destinationMasked
) {}

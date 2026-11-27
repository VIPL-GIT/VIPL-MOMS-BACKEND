package com.tattvamedha.moms.auth.dto.response;

import java.util.UUID;

public record StaffAccessProvisioningResponse(
        UUID authUserId,
        String status,
        String destinationMasked
) { }

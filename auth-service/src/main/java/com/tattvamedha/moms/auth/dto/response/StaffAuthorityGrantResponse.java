package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Fine-grained authority currently assigned directly to an Administration-managed staff identity. */
public record StaffAuthorityGrantResponse(
        UUID id,
        UUID authUserId,
        UUID staffId,
        String authorityCode,
        Instant createdAt,
        Instant updatedAt
) {}

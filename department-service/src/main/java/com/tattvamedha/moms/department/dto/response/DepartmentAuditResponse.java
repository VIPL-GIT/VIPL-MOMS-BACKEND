package com.tattvamedha.moms.department.dto.response;

import java.time.Instant;
import java.util.UUID;

public record DepartmentAuditResponse(
        UUID id,
        UUID actorId,
        String action,
        String entityType,
        UUID entityId,
        String description,
        String correlationId,
        Instant createdAt
) {}

package com.tattvamedha.moms.department.dto.response;

import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import java.time.Instant;
import java.util.UUID;

public record DepartmentStatusHistoryResponse(
        UUID id,
        DepartmentStatus fromStatus,
        DepartmentStatus toStatus,
        String reason,
        UUID changedBy,
        Instant createdAt
) {}

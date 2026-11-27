package com.tattvamedha.moms.department.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DepartmentHeadAssignmentResponse(
        UUID id,
        UUID staffId,
        String staffDisplayName,
        LocalDate startedOn,
        LocalDate endedOn,
        boolean active,
        String notes,
        Instant createdAt
) {}

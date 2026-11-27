package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import java.time.Instant;
import java.util.UUID;

public record UserRoleAssignmentResponse(
        UUID assignmentId,
        UUID roleId,
        String roleCode,
        String roleName,
        UUID organizationId,
        UUID hospitalId,
        UUID departmentId,
        AssignmentStatus status,
        Instant effectiveFrom,
        Instant effectiveUntil) { }

package com.tattvamedha.moms.auth.dto.request;


import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public record AssignRoleRequest(
        @NotNull UUID roleId,
        UUID organizationId,
        UUID hospitalId,
        UUID departmentId,
        Instant effectiveFrom,
        Instant effectiveUntil) { }

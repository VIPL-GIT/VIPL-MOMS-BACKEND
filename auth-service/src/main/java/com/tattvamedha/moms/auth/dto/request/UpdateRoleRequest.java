package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import jakarta.validation.constraints.Size;

/** Edit a role. Only non-null values change; system roles can only change their description. */
public record UpdateRoleRequest(
        @Size(min = 1, max = 150) String name,
        @Size(max = 1000) String description,
        RoleStatus status) { }

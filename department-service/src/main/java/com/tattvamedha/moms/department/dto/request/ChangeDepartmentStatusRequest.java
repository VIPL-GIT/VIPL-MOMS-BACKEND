package com.tattvamedha.moms.department.dto.request;

import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChangeDepartmentStatusRequest(
        @NotNull DepartmentStatus status,
        @NotBlank @Size(max = 500) String reason
) {}

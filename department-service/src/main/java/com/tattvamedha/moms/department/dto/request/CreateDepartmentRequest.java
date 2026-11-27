package com.tattvamedha.moms.department.dto.request;

import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateDepartmentRequest(
        @NotNull UUID tenantId,
        @NotNull UUID hospitalId,
        UUID parentDepartmentId,
        @NotBlank @Size(max = 60) String departmentCode,
        @NotBlank @Size(max = 180) String departmentName,
        @Size(max = 80) String shortName,
        @NotNull DepartmentType departmentType,
        @Size(max = 1000) String description,
        @Email @Size(max = 200) String email,
        @Size(max = 30) String phone,
        @Size(max = 80) String costCenterCode
) {}

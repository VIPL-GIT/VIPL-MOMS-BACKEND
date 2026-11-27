package com.tattvamedha.moms.department.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DepartmentSpecialtyRequest(
        @NotBlank @Size(max = 60) String specialtyCode,
        @NotBlank @Size(max = 180) String specialtyName,
        @Size(max = 500) String description
) {}

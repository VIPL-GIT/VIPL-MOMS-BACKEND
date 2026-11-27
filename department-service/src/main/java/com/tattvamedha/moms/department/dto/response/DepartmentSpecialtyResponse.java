package com.tattvamedha.moms.department.dto.response;

import java.util.UUID;

public record DepartmentSpecialtyResponse(
        UUID id,
        String specialtyCode,
        String specialtyName,
        String description,
        boolean active
) {}

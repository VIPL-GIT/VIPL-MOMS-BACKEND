package com.tattvamedha.moms.department.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record DepartmentLocationMappingRequest(
        @NotNull UUID serviceLocationId,
        @Size(max = 80) String locationCode,
        @NotBlank @Size(max = 180) String locationName,
        @Size(max = 80) String locationType
) {}

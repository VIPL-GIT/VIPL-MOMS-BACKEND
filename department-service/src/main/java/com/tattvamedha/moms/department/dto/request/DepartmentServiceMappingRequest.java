package com.tattvamedha.moms.department.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record DepartmentServiceMappingRequest(
        @NotNull UUID healthcareServiceId,
        @Size(max = 80) String serviceCode,
        @NotBlank @Size(max = 180) String serviceName
) {}

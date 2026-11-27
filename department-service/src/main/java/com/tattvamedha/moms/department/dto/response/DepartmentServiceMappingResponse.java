package com.tattvamedha.moms.department.dto.response;

import java.util.UUID;

public record DepartmentServiceMappingResponse(
        UUID id,
        UUID healthcareServiceId,
        String serviceCode,
        String serviceName,
        boolean active
) {}

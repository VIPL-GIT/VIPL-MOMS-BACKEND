package com.tattvamedha.moms.department.dto.response;

import java.util.UUID;

public record DepartmentLocationMappingResponse(
        UUID id,
        UUID serviceLocationId,
        String locationCode,
        String locationName,
        String locationType,
        boolean active
) {}

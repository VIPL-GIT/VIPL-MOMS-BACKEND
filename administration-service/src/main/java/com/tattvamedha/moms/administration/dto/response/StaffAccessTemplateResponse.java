package com.tattvamedha.moms.administration.dto.response;

import com.tattvamedha.moms.administration.entity.enums.StaffType;
import java.util.List;

public record StaffAccessTemplateResponse(
        StaffType staffType,
        String recommendedRoleCode,
        boolean webAccessRecommended,
        boolean mobileAccessRecommended,
        List<ModulePermissionResponse> modulePermissions
) {}

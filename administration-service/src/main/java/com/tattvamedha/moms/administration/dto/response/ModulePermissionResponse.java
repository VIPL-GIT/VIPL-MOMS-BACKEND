package com.tattvamedha.moms.administration.dto.response;

import java.util.List;

public record ModulePermissionResponse(
        String moduleCode,
        String moduleName,
        boolean canRead,
        boolean canCreate,
        boolean canUpdate,
        boolean canDelete,
        boolean canApprove,
        boolean canExport,
        List<String> authorities
) {}

package com.tattvamedha.moms.administration.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ModulePermissionRequest(
        @NotBlank @Size(max = 100) String moduleCode,
        boolean canRead,
        boolean canCreate,
        boolean canUpdate,
        boolean canDelete,
        boolean canApprove,
        boolean canExport
) {}

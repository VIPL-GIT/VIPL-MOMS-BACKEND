package com.tattvamedha.moms.administration.dto.request;

import com.tattvamedha.moms.administration.entity.enums.InvitationChannel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;

public record StaffAccessRequest(
        boolean webAccessEnabled,
        boolean mobileAccessEnabled,
        @NotNull InvitationChannel invitationChannel,
        @NotNull @Size(max = 10) Set<@Size(max = 100) String> roleCodes,
        @NotNull @Size(max = 50) List<@Valid ModulePermissionRequest> modulePermissions
) {}

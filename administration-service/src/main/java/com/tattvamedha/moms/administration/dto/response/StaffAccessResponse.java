package com.tattvamedha.moms.administration.dto.response;

import com.tattvamedha.moms.administration.entity.enums.InvitationChannel;
import com.tattvamedha.moms.administration.entity.enums.PortalAccessStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StaffAccessResponse(
        UUID staffId,
        UUID authUserId,
        boolean webAccessEnabled,
        boolean mobileAccessEnabled,
        PortalAccessStatus accessStatus,
        InvitationChannel invitationChannel,
        String invitationDestinationMasked,
        List<String> roleCodes,
        List<ModulePermissionResponse> modulePermissions,
        List<String> effectiveAuthorities,
        Instant lastProvisionedAt,
        Instant lastAccessSyncAt,
        String lastProvisioningError,
        boolean authProvisioningEnabled
) {}

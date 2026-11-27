package com.tattvamedha.moms.administration.integration.auth;

import java.util.List;
import java.util.UUID;

public record AuthStaffProvisioningRequest(
        UUID staffId,
        UUID personId,
        UUID tenantId,
        UUID hospitalId,
        UUID departmentId,
        String employeeCode,
        String displayName,
        String workEmail,
        String mobile,
        boolean webAccessEnabled,
        boolean mobileAccessEnabled,
        List<String> roles,
        List<String> authorities,
        boolean sendInvitation,
        String invitationChannel
) {}

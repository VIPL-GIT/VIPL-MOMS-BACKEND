package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record StaffAccessProvisioningRequest(
        @NotNull UUID staffId,
        UUID personId,
        @NotNull UUID tenantId,
        UUID hospitalId,
        UUID departmentId,
        @NotBlank @Size(max = 100) String employeeCode,
        @NotBlank @Size(max = 200) String displayName,
        @Email @Size(max = 200) String workEmail,
        @Size(max = 30) String mobile,
        boolean webAccessEnabled,
        boolean mobileAccessEnabled,
        @Size(max = 50) List<String> roles,
        @Size(max = 500) List<String> authorities,
        boolean sendInvitation,
        @Size(max = 40) String invitationChannel
) { }

package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Prime Super Admin creates a super administrator.
 * TENANT_SUPER_ADMIN manages one organization (tenant) and all its hospitals;
 * HOSPITAL_SUPER_ADMIN manages one hospital of a tenant.
 */
public record CreateSuperAdminRequest(
        @NotNull SuperAdminLevel level,
        @NotBlank @Size(min = 3, max = 100) String username,
        @NotBlank @Size(max = 200) String displayName,
        @Email @Size(max = 200) String email,
        @Pattern(regexp = "^[+]?[0-9]{8,15}$") String mobileNumber,
        @NotNull UUID organizationId,
        UUID primaryHospitalId,
        @Size(max = 500) String reason) {

    public enum SuperAdminLevel {
        TENANT_SUPER_ADMIN,
        HOSPITAL_SUPER_ADMIN;

        public String roleCode() {
            return name();
        }
    }
}

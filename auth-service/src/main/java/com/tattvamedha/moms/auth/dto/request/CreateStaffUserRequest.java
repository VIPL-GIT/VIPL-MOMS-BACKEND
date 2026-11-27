package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

/** Staff accounts are created only by authorized hospital administrators. */
public record CreateStaffUserRequest(
        UUID personId,
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(max = 200) String displayName,
        @Email @Size(max = 200) String email,
        @Pattern(regexp = "^[+]?[0-9]{8,15}$") String mobileNumber,
        @NotNull UUID organizationId,
        @NotNull UUID primaryHospitalId,
        UUID departmentId,
        @NotEmpty Set<UUID> roleIds) { }

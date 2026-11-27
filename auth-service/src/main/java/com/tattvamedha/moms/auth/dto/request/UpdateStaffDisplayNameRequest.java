package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateStaffDisplayNameRequest(
        @NotBlank @Size(max = 200) String displayName) { }

package com.tattvamedha.moms.auth.dto.request;


import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreatePermissionRequest(
        @NotBlank @Size(max=160) String code,
        @NotBlank @Size(max=80) String moduleCode,
        @NotBlank @Size(max=80) String resourceCode,
        @NotBlank @Size(max=80) String actionCode,
        @Size(max=1000) String description) { }

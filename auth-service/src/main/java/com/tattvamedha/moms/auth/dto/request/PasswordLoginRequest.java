package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordLoginRequest(
        @NotBlank String identifier,
        @NotBlank @Size(min = 8, max = 128) String password) { }

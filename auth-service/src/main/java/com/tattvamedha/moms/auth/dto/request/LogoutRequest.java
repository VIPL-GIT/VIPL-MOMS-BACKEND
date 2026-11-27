package com.tattvamedha.moms.auth.dto.request;


import jakarta.validation.constraints.NotBlank;

public record LogoutRequest(@NotBlank String refreshToken) { }

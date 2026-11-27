package com.tattvamedha.moms.auth.dto.request;


import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(@NotBlank String refreshToken) { }

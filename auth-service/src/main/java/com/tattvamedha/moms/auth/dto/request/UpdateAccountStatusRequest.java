package com.tattvamedha.moms.auth.dto.request;


import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(@NotNull AccountStatus status, @NotBlank String reason) { }

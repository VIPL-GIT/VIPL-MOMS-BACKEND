package com.tattvamedha.moms.tenant.dto.request;
import jakarta.validation.constraints.*;
public record TenantConfigurationRequest(
 @NotBlank @Size(max=150) String configKey,
 @NotNull String configValue,
 @NotBlank @Size(max=30) String valueType,
 @Size(max=500) String description,
 boolean encrypted) {}

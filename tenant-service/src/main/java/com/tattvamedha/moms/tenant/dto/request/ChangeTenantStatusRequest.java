package com.tattvamedha.moms.tenant.dto.request;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import jakarta.validation.constraints.*;
public record ChangeTenantStatusRequest(@NotNull TenantStatus status,
                                        @NotBlank @Size(max=500) String reason) {}

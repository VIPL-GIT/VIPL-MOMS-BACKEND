package com.tattvamedha.moms.tenant.dto.request;
import com.tattvamedha.moms.tenant.entity.enums.SubscriptionStatus;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
public record TenantSubscriptionRequest(
 @NotBlank @Size(max=80) String planCode, @NotBlank @Size(max=150) String planName,
 @NotNull SubscriptionStatus status, @NotNull LocalDate startsOn, LocalDate endsOn,
 @PositiveOrZero Integer maximumHospitals, @PositiveOrZero Integer maximumUsers,
 boolean autoRenew, @Size(max=1000) String notes) {}

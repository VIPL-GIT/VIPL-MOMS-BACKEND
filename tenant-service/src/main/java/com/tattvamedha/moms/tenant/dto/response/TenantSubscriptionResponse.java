package com.tattvamedha.moms.tenant.dto.response;
import com.tattvamedha.moms.tenant.entity.enums.SubscriptionStatus;
import java.time.LocalDate; import java.util.UUID;
public record TenantSubscriptionResponse(UUID id, String planCode, String planName,
 SubscriptionStatus status, LocalDate startsOn, LocalDate endsOn,
 Integer maximumHospitals, Integer maximumUsers, boolean autoRenew, String notes) {}
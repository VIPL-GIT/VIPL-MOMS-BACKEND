package com.tattvamedha.moms.treatment.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;

/** Create / update payload for Referral. Scope (tenant, hospital) is never accepted from the client. */
public record ReferralRequest(
        @NotNull(message = "Encounter is required") UUID encounterId,
        @NotNull(message = "Referral type is required") ReferralType referralType,
        UUID toDepartmentId,
        UUID toDoctorId,
        @Size(max = 250, message = "External facility must be at most 250 characters") String externalFacility,
        @NotBlank(message = "Reason is required") @Size(max = 1000, message = "Reason must be at most 1000 characters") String reason,
        @NotNull(message = "Priority is required") OrderPriority priority) {
}

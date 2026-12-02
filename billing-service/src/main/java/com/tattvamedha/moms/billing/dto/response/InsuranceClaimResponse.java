package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;

/** API representation of Insurance claim. */
public record InsuranceClaimResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String claimNumber,
        UUID invoiceId,
        UUID patientId,
        String insurerName,
        String tpaName,
        String policyNumber,
        String preAuthorizationNumber,
        BigDecimal claimedAmount,
        BigDecimal approvedAmount,
        BigDecimal settledAmount,
        ClaimStatus status,
        Instant submittedAt,
        Instant settledAt,
        String remarks,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        String payerType) {
}

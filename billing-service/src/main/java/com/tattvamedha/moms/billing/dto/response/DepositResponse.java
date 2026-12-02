package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;

/** API representation of Advance deposit. */
public record DepositResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String depositNumber,
        UUID patientId,
        String patientName,
        UUID admissionId,
        BigDecimal amount,
        BigDecimal balance,
        PaymentMode paymentMode,
        String transactionReference,
        Instant receivedAt,
        DepositStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        BigDecimal refundedAmount,
        UUID receivedBy,
        String reconciliationStatus) {
}

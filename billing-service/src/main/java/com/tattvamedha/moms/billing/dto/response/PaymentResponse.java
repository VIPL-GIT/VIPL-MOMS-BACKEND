package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;

/** API representation of Payment. */
public record PaymentResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String receiptNumber,
        UUID invoiceId,
        UUID patientId,
        BigDecimal amount,
        PaymentMode paymentMode,
        String transactionReference,
        UUID depositId,
        Instant receivedAt,
        UUID receivedBy,
        PaymentStatus status,
        String idempotencyKey,
        String reversalReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        String reconciliationStatus,
        UUID reconciledBy,
        Instant reconciledAt,
        String reconciliationNote) {
}

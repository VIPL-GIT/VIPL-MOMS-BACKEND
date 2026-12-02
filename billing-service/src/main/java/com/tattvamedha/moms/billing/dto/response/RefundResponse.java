package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;

/** API representation of Refund. */
public record RefundResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String refundNumber,
        UUID invoiceId,
        UUID paymentId,
        BigDecimal amount,
        String reason,
        PaymentMode refundMode,
        RefundStatus status,
        UUID requestedBy,
        UUID approvedBy,
        Instant approvedAt,
        Instant paidAt,
        String transactionReference,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        UUID depositId,
        UUID patientId) {
}

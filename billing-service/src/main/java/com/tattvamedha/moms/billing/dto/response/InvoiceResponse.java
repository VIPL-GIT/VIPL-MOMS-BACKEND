package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;

/** API representation of Invoice. */
public record InvoiceResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String invoiceNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        UUID encounterId,
        UUID admissionId,
        InvoiceType invoiceType,
        PayerType payerType,
        InvoiceStatus status,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        String discountReason,
        UUID discountApprovedBy,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal refundedAmount,
        BigDecimal balanceDue,
        Instant issuedAt,
        LocalDate dueDate,
        Instant cancelledAt,
        String cancellationReason,
        String notes,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        BigDecimal payerAmount,
        BigDecimal patientAmount,
        BigDecimal payerSettledAmount,
        BigDecimal creditAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        String discountStatus,
        BigDecimal discountPercent,
        BigDecimal discountRequestedAmount,
        String discountRequestedReason,
        UUID discountRequestedBy,
        Instant discountRequestedAt,
        Instant discountApprovedAt,
        String discountApprovalPermission,
        String discountRejectionReason,
        boolean finalBill) {
}

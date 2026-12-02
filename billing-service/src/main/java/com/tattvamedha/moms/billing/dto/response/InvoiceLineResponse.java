package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Invoice line. */
public record InvoiceLineResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID invoiceId,
        UUID chargeId,
        String description,
        String chargeCategory,
        String hsnSacCode,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal taxPercent,
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        long version,
        BigDecimal discountAmount,
        BigDecimal finalTaxAmount,
        BigDecimal finalNetAmount) {
}

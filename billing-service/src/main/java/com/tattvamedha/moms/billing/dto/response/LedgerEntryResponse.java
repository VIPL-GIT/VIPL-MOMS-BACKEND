package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;

/** API representation of Ledger entry. */
public record LedgerEntryResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        LedgerEntryType entryType,
        UUID patientId,
        UUID invoiceId,
        String referenceType,
        UUID referenceId,
        BigDecimal debit,
        BigDecimal credit,
        String narration,
        Instant occurredAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}

package com.tattvamedha.moms.billing.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;

/** Append-only financial ledger (debit = amount owed by patient, credit = amount paid/credited). */
@Getter
@Setter
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry extends HospitalScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false)
    private LedgerEntryType entryType;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "invoice_id", updatable = false)
    private UUID invoiceId;

    @Column(name = "reference_type", nullable = false, updatable = false, length = 40)
    private String referenceType;

    @Column(name = "reference_id", nullable = false, updatable = false)
    private UUID referenceId;

    @Column(name = "debit", nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal debit;

    @Column(name = "credit", nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal credit;

    @Column(name = "narration", updatable = false, length = 300)
    private String narration;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
}

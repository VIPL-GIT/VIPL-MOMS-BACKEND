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

/** Phase 24: a credit against an issued invoice (returned medicine, reversed service). The invoice itself never changes. */
@Getter
@Setter
@Entity
@Table(name = "credit_notes")
public class CreditNote extends HospitalScopedEntity {

    @Column(name = "credit_note_number", nullable = false, updatable = false, length = 30)
    private String creditNoteNumber;

    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "issued_by")
    private UUID issuedBy;

    @Column(name = "issued_by_name", length = 200)
    private String issuedByName;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;
}

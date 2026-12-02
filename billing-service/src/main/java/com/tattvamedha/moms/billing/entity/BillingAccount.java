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

/**
 * Phase 24: the financial account of one visit - an OPD encounter (or the appointment before it opens), an IPD
 * admission, or a walk-in day. Every charge belongs to exactly one account; invoices, deposits, payments, credit notes
 * and the settlement hang off it. Totals are always computed from those records, never stored here.
 */
@Getter
@Setter
@Entity
@Table(name = "billing_accounts")
public class BillingAccount extends HospitalScopedEntity {

    @Column(name = "account_number", nullable = false, updatable = false, length = 40)
    private String accountNumber;

    @Column(name = "account_type", nullable = false, length = 20)
    private String accountType;

    @Column(name = "visit_key", nullable = false, updatable = false, length = 120)
    private String visitKey;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "admission_id")
    private UUID admissionId;

    @Column(name = "appointment_id")
    private UUID appointmentId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "payer_type", nullable = false, length = 30)
    private String payerType = "SELF";

    @Column(name = "payer_name", length = 200)
    private String payerName;

    @Column(name = "payer_policy_number", length = 100)
    private String payerPolicyNumber;

    @Column(name = "payer_member_id", length = 100)
    private String payerMemberId;

    @Column(name = "payer_preauth_number", length = 100)
    private String payerPreauthNumber;

    @Column(name = "payer_tariff_class", length = 40)
    private String payerTariffClass;

    @Column(name = "payer_coverage_limit", precision = 14, scale = 2)
    private BigDecimal payerCoverageLimit;

    @Column(name = "payer_copay_percent", precision = 5, scale = 2)
    private BigDecimal payerCopayPercent;

    @Column(name = "payer_deductible", precision = 14, scale = 2)
    private BigDecimal payerDeductible;

    @Column(name = "payer_excluded_categories", length = 300)
    private String payerExcludedCategories;

    @Column(name = "payer_notes", length = 1000)
    private String payerNotes;

    @Column(name = "payer_updated_at")
    private Instant payerUpdatedAt;

    @Column(name = "payer_updated_by")
    private UUID payerUpdatedBy;

    /** Room-charge rules frozen when the admission's first room period is computed (policy changes apply to new admissions). */
    @Column(name = "room_policy", length = 1000)
    private String roomPolicy;

    /** Set at financial settlement: room charges never accrue past this moment. */
    @Column(name = "room_charges_through")
    private Instant roomChargesThrough;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "settled_by")
    private UUID settledBy;

    @Column(name = "settled_by_name", length = 200)
    private String settledByName;

    @Column(name = "settlement_note", length = 1000)
    private String settlementNote;

    @Column(name = "settlement_count", nullable = false)
    private int settlementCount;

    @Column(name = "late_charge_pending", nullable = false)
    private boolean lateChargePending;

    @Column(name = "merged_into_id")
    private UUID mergedIntoId;
}

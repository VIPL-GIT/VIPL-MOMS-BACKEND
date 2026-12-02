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
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;

/** A billable event posted by a clinical service. Unique per idempotency key - redelivery never duplicates. */
@Getter
@Setter
@Entity
@Table(name = "charges")
public class Charge extends HospitalScopedEntity {

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 200)
    private String idempotencyKey;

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

    @Column(name = "source_service", nullable = false, length = 60)
    private String sourceService;

    @Column(name = "source_type", nullable = false, length = 40)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "service_id")
    private UUID serviceId;

    @Column(name = "service_code", length = 40)
    private String serviceCode;

    @Column(name = "description", nullable = false, length = 300)
    private String description;

    @Column(name = "charge_category", nullable = false, length = 40)
    private String chargeCategory;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "tax_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxPercent;

    @Column(name = "hsn_sac_code", length = 12)
    private String hsnSacCode;

    @Column(name = "discount_allowed", nullable = false)
    private boolean discountAllowed = true;

    @Column(name = "gross_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "tax_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "net_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "ordered_by_staff_id")
    private UUID orderedByStaffId;

    @Column(name = "charged_at", nullable = false)
    private Instant chargedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ChargeStatus status = ChargeStatus.UNBILLED;

    @Column(name = "reversal_of_id")
    private UUID reversalOfId;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "tariff_class", length = 40)
    private String tariffClass;

    @Column(name = "price_source", length = 60)
    private String priceSource;

    @Column(name = "price_date")
    private java.time.LocalDate priceDate;

    @Column(name = "tax_basis", length = 80)
    private String taxBasis;

    @Column(name = "period_start")
    private Instant periodStart;

    @Column(name = "period_end")
    private Instant periodEnd;

    @Column(name = "credits_charge_id")
    private UUID creditsChargeId;

    @Column(name = "credit_note_id")
    private UUID creditNoteId;

    @Column(name = "manual_reason", length = 500)
    private String manualReason;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;
}

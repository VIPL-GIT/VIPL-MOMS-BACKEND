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
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;

/** Invoice record. */
@Getter
@Setter
@Entity
@Table(name = "invoices")
public class Invoice extends HospitalScopedEntity {

    @Column(name = "invoice_number", nullable = false, updatable = false, length = 30)
    private String invoiceNumber;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type", nullable = false)
    private InvoiceType invoiceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "payer_type", nullable = false)
    private PayerType payerType = PayerType.SELF;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private InvoiceStatus status = InvoiceStatus.DRAFT;

    @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal discountAmount = new BigDecimal("0");

    @Column(name = "discount_reason", length = 500)
    private String discountReason;

    @Column(name = "discount_approved_by")
    private UUID discountApprovedBy;

    @Column(name = "tax_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "paid_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal paidAmount = new BigDecimal("0");

    @Column(name = "refunded_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal refundedAmount = new BigDecimal("0");

    @Column(name = "balance_due", nullable = false, precision = 14, scale = 2)
    private BigDecimal balanceDue;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "payer_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal payerAmount = BigDecimal.ZERO;

    @Column(name = "patient_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal patientAmount = BigDecimal.ZERO;

    @Column(name = "payer_settled_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal payerSettledAmount = BigDecimal.ZERO;

    @Column(name = "credit_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal creditAmount = BigDecimal.ZERO;

    @Column(name = "cgst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal cgstAmount = BigDecimal.ZERO;

    @Column(name = "sgst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal sgstAmount = BigDecimal.ZERO;

    @Column(name = "igst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal igstAmount = BigDecimal.ZERO;

    @Column(name = "discount_status", nullable = false, length = 20)
    private String discountStatus = "NONE";

    @Column(name = "discount_percent")
    private BigDecimal discountPercent;

    @Column(name = "discount_requested_amount")
    private BigDecimal discountRequestedAmount;

    @Column(name = "discount_requested_reason", length = 500)
    private String discountRequestedReason;

    @Column(name = "discount_requested_by")
    private UUID discountRequestedBy;

    @Column(name = "discount_requested_at")
    private Instant discountRequestedAt;

    @Column(name = "discount_approved_at")
    private Instant discountApprovedAt;

    @Column(name = "discount_approval_permission", length = 80)
    private String discountApprovalPermission;

    @Column(name = "discount_rejection_reason", length = 500)
    private String discountRejectionReason;

    @Column(name = "final_bill", nullable = false)
    private boolean finalBill;
}

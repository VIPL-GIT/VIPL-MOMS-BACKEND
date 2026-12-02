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
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;

/** Refund record. */
@Getter
@Setter
@Entity
@Table(name = "refunds")
public class Refund extends HospitalScopedEntity {

    @Column(name = "refund_number", nullable = false, updatable = false, length = 30)
    private String refundNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id", updatable = false)
    private Invoice invoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", updatable = false)
    private Payment payment;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_mode", nullable = false)
    private PaymentMode refundMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RefundStatus status = RefundStatus.REQUESTED;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "transaction_reference", length = 100)
    private String transactionReference;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "patient_id")
    private UUID patientId;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @jakarta.persistence.ManyToOne(fetch = jakarta.persistence.FetchType.LAZY)
    @jakarta.persistence.JoinColumn(name = "deposit_id", updatable = false)
    private Deposit deposit;
}

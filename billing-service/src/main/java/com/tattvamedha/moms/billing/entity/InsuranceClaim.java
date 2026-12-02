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
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;

/** Insurance claim record. */
@Getter
@Setter
@Entity
@Table(name = "insurance_claims")
public class InsuranceClaim extends HospitalScopedEntity {

    @Column(name = "claim_number", nullable = false, updatable = false, length = 30)
    private String claimNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "insurer_name", nullable = false, length = 200)
    private String insurerName;

    @Column(name = "tpa_name", length = 200)
    private String tpaName;

    @Column(name = "policy_number", nullable = false, length = 100)
    private String policyNumber;

    @Column(name = "pre_authorization_number", length = 100)
    private String preAuthorizationNumber;

    @Column(name = "claimed_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal claimedAmount;

    @Column(name = "approved_amount", precision = 14, scale = 2)
    private BigDecimal approvedAmount;

    @Column(name = "settled_amount", precision = 14, scale = 2)
    private BigDecimal settledAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status = ClaimStatus.DRAFT;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "remarks", length = 1000)
    private String remarks;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "payer_type", length = 30)
    private String payerType;
}

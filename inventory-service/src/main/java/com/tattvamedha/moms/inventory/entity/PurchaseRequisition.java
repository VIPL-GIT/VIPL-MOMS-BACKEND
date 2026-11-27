package com.tattvamedha.moms.inventory.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.inventory.entity.enums.RequisitionStatus;

/** Purchase requisition record. */
@Getter
@Setter
@Entity
@Table(name = "purchase_requisitions")
public class PurchaseRequisition extends HospitalScopedEntity {

    @Column(name = "requisition_number", nullable = false, updatable = false, length = 30)
    private String requisitionNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private InventoryStore store;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "justification", nullable = false, length = 1000)
    private String justification;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RequisitionStatus status = RequisitionStatus.SUBMITTED;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_remarks", length = 500)
    private String decisionRemarks;
}

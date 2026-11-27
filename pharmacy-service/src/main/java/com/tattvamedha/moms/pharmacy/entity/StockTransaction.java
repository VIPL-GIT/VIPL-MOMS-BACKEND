package com.tattvamedha.moms.pharmacy.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;

/** Append-only stock ledger; every quantity change of a batch is recorded with its balance and reason. */
@Getter
@Setter
@Entity
@Table(name = "stock_transactions")
public class StockTransaction extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, updatable = false)
    private MedicineBatch batch;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, updatable = false)
    private StockTxnType transactionType;

    @Column(name = "quantity", nullable = false, updatable = false)
    private Integer quantity;

    @Column(name = "balance_after", nullable = false, updatable = false)
    private Integer balanceAfter;

    @Column(name = "reference_type", updatable = false, length = 40)
    private String referenceType;

    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @Column(name = "reason", updatable = false, length = 500)
    private String reason;

    @Column(name = "performed_by", updatable = false)
    private UUID performedBy;
}

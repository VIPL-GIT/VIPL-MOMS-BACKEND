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
import com.tattvamedha.moms.inventory.entity.enums.MovementType;

/** Stock movement record. */
@Getter
@Setter
@Entity
@Table(name = "stock_movements")
public class StockMovement extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "balance_id", nullable = false, updatable = false)
    private StockBalance balance;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, updatable = false)
    private MovementType movementType;

    @Column(name = "quantity", nullable = false, updatable = false)
    private Integer quantity;

    @Column(name = "balance_after", nullable = false, updatable = false)
    private Integer balanceAfter;

    @Column(name = "reference_type", updatable = false, length = 40)
    private String referenceType;

    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @Column(name = "issued_to_department_id", updatable = false)
    private UUID issuedToDepartmentId;

    @Column(name = "reason", updatable = false, length = 500)
    private String reason;

    @Column(name = "performed_by", updatable = false)
    private UUID performedBy;
}

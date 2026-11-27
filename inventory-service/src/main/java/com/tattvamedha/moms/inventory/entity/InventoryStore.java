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
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** Store record. */
@Getter
@Setter
@Entity
@Table(name = "inventory_stores")
public class InventoryStore extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "central_store", nullable = false)
    private boolean centralStore = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;
}

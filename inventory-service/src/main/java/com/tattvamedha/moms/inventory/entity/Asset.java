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
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;

/** Biomedical / facility equipment register. */
@Getter
@Setter
@Entity
@Table(name = "assets")
public class Asset extends HospitalScopedEntity {

    @Column(name = "asset_tag", nullable = false, updatable = false, length = 40)
    private String assetTag;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "category", nullable = false, length = 80)
    private String category;

    @Column(name = "manufacturer", length = 150)
    private String manufacturer;

    @Column(name = "model", length = 100)
    private String model;

    @Column(name = "serial_number", length = 100)
    private String serialNumber;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "location", length = 200)
    private String location;

    @Column(name = "purchase_date")
    private LocalDate purchaseDate;

    @Column(name = "purchase_cost", precision = 14, scale = 2)
    private BigDecimal purchaseCost;

    @Column(name = "warranty_until")
    private LocalDate warrantyUntil;

    @Column(name = "amc_vendor", length = 150)
    private String amcVendor;

    @Column(name = "amc_until")
    private LocalDate amcUntil;

    @Column(name = "next_maintenance_date")
    private LocalDate nextMaintenanceDate;

    @Column(name = "calibration_due_date")
    private LocalDate calibrationDueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AssetStatus status = AssetStatus.IN_SERVICE;
}

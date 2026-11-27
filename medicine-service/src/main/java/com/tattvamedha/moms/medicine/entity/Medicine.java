package com.tattvamedha.moms.medicine.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;

/** Formulary entry shared by all hospitals of the tenant. Clinical safety rules are recorded, not invented: flags are set by the hospital's pharmacy & therapeutics committee. */
@Getter
@Setter
@Entity
@Table(name = "medicines")
public class Medicine extends TenantScopedEntity {

    @Column(name = "medicine_code", nullable = false, updatable = false, length = 40)
    private String medicineCode;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "generic_name", nullable = false, length = 200)
    private String genericName;

    @Column(name = "brand_name", length = 200)
    private String brandName;

    @Column(name = "manufacturer", length = 200)
    private String manufacturer;

    @Column(name = "strength", nullable = false, length = 60)
    private String strength;

    @Enumerated(EnumType.STRING)
    @Column(name = "dosage_form", nullable = false)
    private DosageForm dosageForm;

    @Column(name = "unit_of_issue", nullable = false, length = 30)
    private String unitOfIssue;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_category", nullable = false)
    private ScheduleCategory scheduleCategory = ScheduleCategory.NONE;

    @Column(name = "controlled_substance", nullable = false)
    private boolean controlledSubstance = false;

    @Column(name = "high_alert", nullable = false)
    private boolean highAlert = false;

    @Column(name = "requires_cold_chain", nullable = false)
    private boolean requiresColdChain = false;

    @Column(name = "hsn_code", length = 8)
    private String hsnCode;

    @Column(name = "gst_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstPercent = new BigDecimal("12");

    @Column(name = "mrp", precision = 12, scale = 2)
    private BigDecimal mrp;

    @Column(name = "billing_service_id")
    private UUID billingServiceId;

    @Column(name = "warnings", length = 2000)
    private String warnings;

    /** The medicine's picture in the central file store (records-service); null when none. */
    @Column(name = "image_file_id")
    private java.util.UUID imageFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MedicineStatus status = MedicineStatus.ACTIVE;
}

package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.treatment.entity.enums.Route;

/** Prescription item record. */
@Getter
@Setter
@Entity
@Table(name = "prescription_items")
public class PrescriptionItem extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private Prescription prescription;

    @Column(name = "medicine_id", nullable = false, updatable = false)
    private UUID medicineId;

    @Column(name = "medicine_name", nullable = false, length = 200)
    private String medicineName;

    @Column(name = "generic_name", length = 200)
    private String genericName;

    @Column(name = "strength", length = 60)
    private String strength;

    @Column(name = "dosage_form", length = 40)
    private String dosageForm;

    @Column(name = "dose", nullable = false, length = 60)
    private String dose;

    @Enumerated(EnumType.STRING)
    @Column(name = "route", nullable = false)
    private Route route;

    @Column(name = "frequency", nullable = false, length = 60)
    private String frequency;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "dispensed_quantity", nullable = false)
    private Integer dispensedQuantity = 0;

    @Column(name = "instructions", length = 500)
    private String instructions;

    /** Set when the prescriber stops this medicine; it then no longer appears as due and cannot be dispensed. */
    @Column(name = "discontinued_at")
    private java.time.Instant discontinuedAt;

    @Column(name = "discontinued_by")
    private java.util.UUID discontinuedBy;

    @Column(name = "discontinue_reason", length = 500)
    private String discontinueReason;

    // ---- Phase 21: structured inpatient schedule (entered by the prescriber; never inferred) ----

    /** Clock times the dose is due each day, "HH:mm" separated by commas, e.g. "08:00,20:00". */
    @Column(name = "administration_times", length = 200)
    private String administrationTimes;

    @Column(name = "start_at")
    private Instant startAt;

    /** Last moment a dose may be due: start + duration, or when the prescriber set it. */
    @Column(name = "stop_at")
    private Instant stopAt;

    /** As needed: no scheduled tasks; doses are charted when given, with a reason. */
    @Column(name = "prn", nullable = false)
    private boolean prn;

    @Column(name = "prn_instructions", length = 500)
    private String prnInstructions;

    /** IV fluid or infusion: nurses start, monitor and stop it; it is not split into doses. */
    @Column(name = "infusion", nullable = false)
    private boolean infusion;

    /** Rate and volume as the prescriber wrote them (never calculated by the system). */
    @Column(name = "infusion_rate", length = 120)
    private String infusionRate;

    @Column(name = "infusion_volume", length = 120)
    private String infusionVolume;

    /** Order on hold: no new doses become due until the prescriber resumes it. */
    @Column(name = "held_at")
    private Instant heldAt;

    @Column(name = "held_by")
    private UUID heldBy;

    @Column(name = "hold_reason", length = 500)
    private String holdReason;
}

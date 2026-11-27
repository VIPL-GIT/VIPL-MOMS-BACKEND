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


/** Prescription item record. */
@Getter
@Setter
@Entity
@Table(name = "pharmacy_prescription_items")
public class PharmacyPrescriptionItem extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private PharmacyPrescription prescription;

    @Column(name = "prescription_item_id", nullable = false, updatable = false)
    private UUID prescriptionItemId;

    @Column(name = "medicine_id", nullable = false)
    private UUID medicineId;

    @Column(name = "medicine_name", nullable = false, length = 200)
    private String medicineName;

    @Column(name = "dose", length = 60)
    private String dose;

    @Column(name = "route", length = 30)
    private String route;

    @Column(name = "frequency", length = 60)
    private String frequency;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(name = "instructions", length = 500)
    private String instructions;

    @Column(name = "quantity_prescribed", nullable = false)
    private Integer quantityPrescribed;

    @Column(name = "quantity_dispensed", nullable = false)
    private Integer quantityDispensed = 0;

    @Column(name = "quantity_returned", nullable = false)
    private Integer quantityReturned = 0;

    /** Set when the prescribing doctor stopped this medicine; no further units may be dispensed. */
    @Column(name = "discontinued_at")
    private java.time.Instant discontinuedAt;

    @Column(name = "discontinue_reason", length = 500)
    private String discontinueReason;
}

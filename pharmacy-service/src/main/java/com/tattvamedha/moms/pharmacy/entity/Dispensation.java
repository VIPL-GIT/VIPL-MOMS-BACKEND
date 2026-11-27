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
import com.tattvamedha.moms.pharmacy.entity.enums.DispensationStatus;

/** Dispensation record. */
@Getter
@Setter
@Entity
@Table(name = "dispensations")
public class Dispensation extends HospitalScopedEntity {

    @Column(name = "dispensation_number", nullable = false, updatable = false, length = 30)
    private String dispensationNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_id", nullable = false, updatable = false)
    private PharmacyPrescription prescription;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false, updatable = false)
    private PharmacyStore store;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "dispensed_at", nullable = false)
    private Instant dispensedAt;

    @Column(name = "dispensed_by", nullable = false)
    private UUID dispensedBy;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DispensationStatus status = DispensationStatus.COMPLETED;

    @Column(name = "counselling_notes", length = 1000)
    private String counsellingNotes;
}

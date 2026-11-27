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
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;

/** Prescription record. */
@Getter
@Setter
@Entity
@Table(name = "pharmacy_prescriptions")
public class PharmacyPrescription extends HospitalScopedEntity {

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @Column(name = "prescription_number", nullable = false, length = 30)
    private String prescriptionNumber;

    @Column(name = "encounter_id", nullable = false)
    private UUID encounterId;

    @Column(name = "admission_id")
    private UUID admissionId;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "prescriber_id", nullable = false)
    private UUID prescriberId;

    @Column(name = "prescriber_name", nullable = false, length = 200)
    private String prescriberName;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RxStatus status = RxStatus.PENDING;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;
}

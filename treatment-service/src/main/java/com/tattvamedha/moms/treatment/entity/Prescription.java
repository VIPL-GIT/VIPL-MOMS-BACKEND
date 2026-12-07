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
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;

/** Prescription record. */
@Getter
@Setter
@Entity
@Table(name = "prescriptions")
public class Prescription extends HospitalScopedEntity {

    @Column(name = "prescription_number", nullable = false, updatable = false, length = 30)
    private String prescriptionNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id", nullable = false, updatable = false)
    private Encounter encounter;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "prescriber_id", nullable = false)
    private UUID prescriberId;

    @Column(name = "prescriber_name", nullable = false, length = 200)
    private String prescriberName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PrescriptionStatus status = PrescriptionStatus.ISSUED;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "allergy_override_reason", length = 500)
    private String allergyOverrideReason;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** Phase 25: the admission problem this prescription treats. */
    @Column(name = "problem_id")
    private UUID problemId;

    /** The ward round in which the doctor issued this prescription (same id as on the round note). */
    @Column(name = "round_session_id", updatable = false)
    private java.util.UUID roundSessionId;
}

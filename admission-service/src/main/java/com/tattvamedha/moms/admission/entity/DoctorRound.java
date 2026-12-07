package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


/** Doctor round record. */
@Getter
@Setter
@Entity
@Table(name = "doctor_rounds")
public class DoctorRound extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "round_at", nullable = false)
    private Instant roundAt;

    @Column(name = "findings", nullable = false, length = 4000)
    private String findings;

    @Column(name = "plan", length = 4000)
    private String plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "round_type", nullable = false, length = 30)
    private com.tattvamedha.moms.admission.entity.enums.RoundType roundType = com.tattvamedha.moms.admission.entity.enums.RoundType.ROUTINE;

    /** ATTENDING, ADMITTING or OTHER at the time of the round; null for rounds recorded before Phase 22d. */
    @Column(name = "doctor_relation", length = 20)
    private String doctorRelation;

    @Enumerated(EnumType.STRING)
    @Column(name = "patient_condition", length = 20)
    private com.tattvamedha.moms.admission.entity.enums.PatientCondition patientCondition;

    @Column(name = "complaints", length = 2000)
    private String complaints;

    @Column(name = "assessment", length = 2000)
    private String assessment;

    @Column(name = "nursing_instructions", length = 2000)
    private String nursingInstructions;

    @Column(name = "next_review_at")
    private Instant nextReviewAt;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_by_name", length = 200)
    private String recordedByName;

    /** Written down by someone else (usually the ward nurse) for the doctor; needs the doctor's confirmation. */
    @Column(name = "recorded_on_behalf", nullable = false)
    private boolean recordedOnBehalf;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    /** When the doctor opened the round workspace (null when the round was written without it). */
    @Column(name = "started_at")
    private Instant startedAt;

    /** The id the round workspace gave this round; orders placed during it carry the same id (treatment-service). */
    @Column(name = "round_session_id", updatable = false)
    private java.util.UUID roundSessionId;
}

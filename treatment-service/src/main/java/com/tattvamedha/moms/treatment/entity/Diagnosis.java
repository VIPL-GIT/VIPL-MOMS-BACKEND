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
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisStatus;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisType;

/** Diagnosis record. */
@Getter
@Setter
@Entity
@Table(name = "diagnoses")
public class Diagnosis extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id", nullable = false, updatable = false)
    private Encounter encounter;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "icd10_code", length = 10)
    private String icd10Code;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "diagnosis_type", nullable = false)
    private DiagnosisType diagnosisType;

    @Column(name = "primary_diagnosis", nullable = false)
    private boolean primaryDiagnosis = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DiagnosisStatus status = DiagnosisStatus.ACTIVE;

    @Column(name = "notes", length = 1000)
    private String notes;

    /** The diagnosis this one corrects (amendment of a completed encounter). */
    @Column(name = "supersedes_id")
    private UUID supersedesId;

    @Column(name = "amendment_reason", length = 500)
    private String amendmentReason;

    /** Clinician (staff ID) who made the amendment. */
    @Column(name = "amended_by")
    private UUID amendedBy;
}

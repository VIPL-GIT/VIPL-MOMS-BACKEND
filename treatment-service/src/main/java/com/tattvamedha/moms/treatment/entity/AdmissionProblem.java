package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Phase 25: one condition treated during an admission. Several can be active; exactly one may be the primary. Changes
 * are recorded in admission_problem_events; a wrong entry is marked ENTERED_IN_ERROR, never deleted.
 */
@Getter
@Setter
@Entity
@Table(name = "admission_problems")
public class AdmissionProblem extends HospitalScopedEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "admission_id", nullable = false, updatable = false)
    private UUID admissionId;

    @Column(name = "encounter_id", updatable = false)
    private UUID encounterId;

    @Column(name = "diagnosis_id")
    private UUID diagnosisId;

    @Column(name = "longitudinal_problem_id")
    private UUID longitudinalProblemId;

    @Column(name = "code", length = 20)
    private String code;

    @Column(name = "coding_system", length = 20)
    private String codingSystem;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Column(name = "classification", nullable = false, length = 10)
    private String classification;

    @Column(name = "certainty", nullable = false, length = 15)
    private String certainty = "PROVISIONAL";

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "onset_date")
    private LocalDate onsetDate;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "recorded_by", updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_by_name", updatable = false, length = 200)
    private String recordedByName;

    @Column(name = "responsible_department_id")
    private UUID responsibleDepartmentId;

    @Column(name = "responsible_department_name", length = 200)
    private String responsibleDepartmentName;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "status_changed_at")
    private Instant statusChangedAt;

    @Column(name = "status_changed_by")
    private UUID statusChangedBy;

    @Column(name = "status_changed_by_name", length = 200)
    private String statusChangedByName;

    @Column(name = "status_reason", length = 500)
    private String statusReason;
}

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
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;

/** A clinical contact between a patient and a clinician; every vital, diagnosis, order and prescription references exactly one encounter. */
@Getter
@Setter
@Entity
@Table(name = "encounters")
public class Encounter extends HospitalScopedEntity {

    @Column(name = "encounter_number", nullable = false, updatable = false, length = 30)
    private String encounterNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_mrn", length = 30)
    private String patientMrn;

    @Column(name = "patient_gender", length = 20)
    private String patientGender;

    @Column(name = "patient_date_of_birth")
    private LocalDate patientDateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(name = "encounter_type", nullable = false, updatable = false)
    private EncounterType encounterType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private EncounterStatus status = EncounterStatus.IN_PROGRESS;

    @Column(name = "appointment_id", updatable = false)
    private UUID appointmentId;

    @Column(name = "admission_id", updatable = false)
    private UUID admissionId;

    @Column(name = "department_id", nullable = false)
    private UUID departmentId;

    /** Department name when the encounter was opened (kept if the department or the doctor's assignment changes). */
    @Column(name = "department_name", length = 200)
    private String departmentName;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "chief_complaint", length = 1000)
    private String chiefComplaint;

    @Column(name = "history_of_present_illness", columnDefinition = "TEXT")
    private String historyOfPresentIllness;

    @Column(name = "examination_notes", columnDefinition = "TEXT")
    private String examinationNotes;

    @Column(name = "clinical_notes", columnDefinition = "TEXT")
    private String clinicalNotes;

    @Column(name = "follow_up_date")
    private LocalDate followUpDate;

    @Column(name = "follow_up_instructions", length = 2000)
    private String followUpInstructions;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** Phase 25: the inpatient consultation request this encounter answers (specialist consultation). */
    @Column(name = "referral_id")
    private UUID referralId;
}

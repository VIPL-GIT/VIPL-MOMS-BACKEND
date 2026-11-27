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
import com.tattvamedha.moms.admission.entity.enums.ArrivalMode;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;

/** Emergency visit record. */
@Getter
@Setter
@Entity
@Table(name = "emergency_visits")
public class EmergencyVisit extends HospitalScopedEntity {

    @Column(name = "er_number", nullable = false, updatable = false, length = 30)
    private String erNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "arrival_at", nullable = false)
    private Instant arrivalAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "arrival_mode", nullable = false)
    private ArrivalMode arrivalMode;

    @Column(name = "chief_complaint", nullable = false, length = 500)
    private String chiefComplaint;

    @Enumerated(EnumType.STRING)
    @Column(name = "triage_level")
    private TriageLevel triageLevel;

    @Column(name = "triage_notes", length = 1000)
    private String triageNotes;

    @Column(name = "triaged_at")
    private Instant triagedAt;

    @Column(name = "triaged_by")
    private UUID triagedBy;

    @Column(name = "assigned_doctor_id")
    private UUID assignedDoctorId;

    @Column(name = "assigned_doctor_name", length = 200)
    private String assignedDoctorName;

    @Column(name = "bay_number", length = 30)
    private String bayNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private EmergencyStatus status = EmergencyStatus.WAITING_TRIAGE;

    @Column(name = "medico_legal_case", nullable = false)
    private boolean medicoLegalCase = false;

    @Column(name = "mlc_number", length = 60)
    private String mlcNumber;

    @Column(name = "police_station", length = 150)
    private String policeStation;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "admission_id")
    private UUID admissionId;

    @Column(name = "disposition_at")
    private Instant dispositionAt;

    @Column(name = "disposition_notes", length = 1000)
    private String dispositionNotes;
}

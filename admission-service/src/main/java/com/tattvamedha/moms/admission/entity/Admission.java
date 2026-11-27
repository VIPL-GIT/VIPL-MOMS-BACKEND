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
import com.tattvamedha.moms.admission.entity.enums.AdmissionSource;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.AdmissionType;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;

/** Admission record. */
@Getter
@Setter
@Entity
@Table(name = "admissions")
public class Admission extends HospitalScopedEntity {

    @Column(name = "admission_number", nullable = false, updatable = false, length = 30)
    private String admissionNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_mrn", length = 30)
    private String patientMrn;

    @Enumerated(EnumType.STRING)
    @Column(name = "admission_type", nullable = false)
    private AdmissionType admissionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "admission_source", nullable = false)
    private AdmissionSource admissionSource;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "emergency_visit_id")
    private UUID emergencyVisitId;

    @Column(name = "admitting_doctor_id", nullable = false)
    private UUID admittingDoctorId;

    @Column(name = "admitting_doctor_name", nullable = false, length = 200)
    private String admittingDoctorName;

    @Column(name = "attending_doctor_id", nullable = false)
    private UUID attendingDoctorId;

    @Column(name = "attending_doctor_name", nullable = false, length = 200)
    private String attendingDoctorName;

    @Column(name = "department_id", nullable = false)
    private UUID departmentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false)
    private Ward ward;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "current_bed_id")
    private WardBed currentBed;

    @Column(name = "admitted_at", nullable = false)
    private Instant admittedAt;

    @Column(name = "expected_discharge_date")
    private LocalDate expectedDischargeDate;

    @Column(name = "provisional_diagnosis", nullable = false, length = 500)
    private String provisionalDiagnosis;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AdmissionStatus status = AdmissionStatus.ADMITTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "discharge_type")
    private DischargeType dischargeType;

    @Column(name = "discharge_initiated_at")
    private Instant dischargeInitiatedAt;

    @Column(name = "discharged_at")
    private Instant dischargedAt;

    @Column(name = "final_diagnosis", length = 1000)
    private String finalDiagnosis;

    @Column(name = "discharge_summary", columnDefinition = "TEXT")
    private String dischargeSummary;

    @Column(name = "follow_up_instructions", length = 2000)
    private String followUpInstructions;

    @Column(name = "follow_up_date")
    private LocalDate followUpDate;

    @Column(name = "nursing_clearance", nullable = false)
    private boolean nursingClearance = false;

    @Column(name = "pharmacy_clearance", nullable = false)
    private boolean pharmacyClearance = false;

    @Column(name = "billing_clearance", nullable = false)
    private boolean billingClearance = false;

    @Column(name = "last_bed_charge_date")
    private LocalDate lastBedChargeDate;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;
}

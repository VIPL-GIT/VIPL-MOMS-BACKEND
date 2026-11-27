package com.tattvamedha.moms.records.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
import com.tattvamedha.moms.records.entity.enums.Verification;

/** Tenant-wide allergy list (an allergy recorded in one branch protects the patient in every branch). */
@Getter
@Setter
@Entity
@Table(name = "patient_allergies")
public class PatientAllergy extends TenantScopedEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "allergen", nullable = false, length = 200)
    private String allergen;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private AllergyCategory category;

    @Column(name = "medicine_id")
    private UUID medicineId;

    @Column(name = "reaction", length = 500)
    private String reaction;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification", nullable = false)
    private Verification verification = Verification.UNCONFIRMED;

    @Column(name = "onset_date")
    private LocalDate onsetDate;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "recorded_hospital_id")
    private UUID recordedHospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RecordStatus status = RecordStatus.ACTIVE;
}

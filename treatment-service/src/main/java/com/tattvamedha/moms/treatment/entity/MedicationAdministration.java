package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One entry on the medication chart: a dose given (or held, refused, missed) for one prescribed item. */
@Getter
@Setter
@Entity
@Table(name = "medication_administrations")
public class MedicationAdministration extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_item_id", nullable = false, updatable = false)
    private PrescriptionItem item;

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Column(name = "admission_id", updatable = false)
    private UUID admissionId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, updatable = false, length = 20)
    private AdministrationOutcome outcome;

    @Column(name = "administered_at", nullable = false, updatable = false)
    private Instant administeredAt;

    @Column(name = "dose_given", length = 120, updatable = false)
    private String doseGiven;

    @Column(name = "route", length = 40, updatable = false)
    private String route;

    @Column(name = "reason", length = 500, updatable = false)
    private String reason;

    @Column(name = "notes", length = 1000, updatable = false)
    private String notes;

    @Column(name = "administered_by", nullable = false, updatable = false)
    private UUID administeredBy;

    @Column(name = "administered_by_name", length = 200, updatable = false)
    private String administeredByName;

    @Column(name = "entered_in_error_at")
    private Instant enteredInErrorAt;

    @Column(name = "entered_in_error_by")
    private UUID enteredInErrorBy;

    @Column(name = "entered_in_error_reason", length = 500)
    private String enteredInErrorReason;

    /** The scheduled dose this entry completes (null for as-needed and unscheduled doses). */
    @Column(name = "dose_task_id", updatable = false)
    private UUID doseTaskId;

    /** Client retry key: the same key returns the same entry instead of a second one. */
    @Column(name = "idempotency_key", length = 80, updatable = false)
    private String idempotencyKey;

    /** How the patient was identified: SCAN (wristband) or MANUAL (with a reason in the notes). */
    @Column(name = "identification", length = 20, updatable = false)
    private String identification;
}

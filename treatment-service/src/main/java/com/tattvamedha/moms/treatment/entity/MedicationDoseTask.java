package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * One scheduled dose of an active inpatient medicine order. It belongs to the admission (the ward is looked up when
 * the worklist is read), not to a nurse. {@code claimedBy} is a short-lived "I am handling this" marker; the person
 * who records the outcome is kept in {@code completedBy} and on the chart entry.
 */
@Getter
@Setter
@Entity
@Table(name = "medication_dose_tasks")
public class MedicationDoseTask extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prescription_item_id", nullable = false, updatable = false)
    private PrescriptionItem item;

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Column(name = "admission_id", nullable = false, updatable = false)
    private UUID admissionId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "due_at", nullable = false, updatable = false)
    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DoseTaskStatus status = DoseTaskStatus.SCHEDULED;

    @Column(name = "claimed_by")
    private UUID claimedBy;

    @Column(name = "claimed_by_name", length = 200)
    private String claimedByName;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "administration_id")
    private UUID administrationId;

    @Column(name = "completed_by")
    private UUID completedBy;

    @Column(name = "completed_by_name", length = 200)
    private String completedByName;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;
}

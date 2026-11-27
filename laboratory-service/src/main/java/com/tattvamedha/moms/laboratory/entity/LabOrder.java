package com.tattvamedha.moms.laboratory.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;

/** Laboratory work item created from a clinical order (one per clinical order, idempotent). */
@Getter
@Setter
@Entity
@Table(name = "lab_orders")
public class LabOrder extends HospitalScopedEntity {

    @Column(name = "clinical_order_id", nullable = false, updatable = false)
    private UUID clinicalOrderId;

    @Column(name = "clinical_order_number", nullable = false, length = 30)
    private String clinicalOrderNumber;

    @Column(name = "encounter_id", nullable = false)
    private UUID encounterId;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_gender", length = 20)
    private String patientGender;

    @Column(name = "patient_date_of_birth")
    private LocalDate patientDateOfBirth;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Column(name = "service_code", length = 40)
    private String serviceCode;

    @Column(name = "service_name", nullable = false, length = 200)
    private String serviceName;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "test_definition_id")
    private LabTestDefinition testDefinition;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private LabOrderStatus status = LabOrderStatus.ORDERED;

    @Column(name = "clinical_notes", length = 1000)
    private String clinicalNotes;

    @Column(name = "ordering_doctor_id")
    private UUID orderingDoctorId;

    @Column(name = "ordering_doctor_name", length = 200)
    private String orderingDoctorName;

    @Column(name = "ordered_at", nullable = false)
    private Instant orderedAt;

    @Column(name = "specimen_number", length = 30)
    private String specimenNumber;

    @Column(name = "collected_at")
    private Instant collectedAt;

    @Column(name = "collected_by")
    private UUID collectedBy;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "result_entered_at")
    private Instant resultEnteredAt;

    @Column(name = "result_entered_by")
    private UUID resultEnteredBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verifier_name", length = 200)
    private String verifierName;

    @Column(name = "rejection_count", nullable = false)
    private Integer rejectionCount = 0;

    @Column(name = "last_rejection_reason", length = 500)
    private String lastRejectionReason;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "critical_result", nullable = false)
    private boolean criticalResult = false;
}

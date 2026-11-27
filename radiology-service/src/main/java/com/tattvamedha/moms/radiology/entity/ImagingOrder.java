package com.tattvamedha.moms.radiology.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.Priority;

/** Imaging order record. */
@Getter
@Setter
@Entity
@Table(name = "imaging_orders")
public class ImagingOrder extends HospitalScopedEntity {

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

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Column(name = "service_name", nullable = false, length = 200)
    private String serviceName;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "examination_id")
    private ImagingExamination examination;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ImagingStatus status = ImagingStatus.ORDERED;

    @Column(name = "clinical_notes", length = 1000)
    private String clinicalNotes;

    @Column(name = "ordering_doctor_name", length = 200)
    private String orderingDoctorName;

    @Column(name = "ordered_at", nullable = false)
    private Instant orderedAt;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "room_name", length = 100)
    private String roomName;

    @Column(name = "performed_at")
    private Instant performedAt;

    @Column(name = "performed_by")
    private UUID performedBy;

    @Column(name = "accession_number", length = 30)
    private String accessionNumber;

    @Column(name = "study_instance_uid", length = 128)
    private String studyInstanceUid;

    @Column(name = "pacs_url", length = 500)
    private String pacsUrl;

    @Column(name = "findings", columnDefinition = "TEXT")
    private String findings;

    @Column(name = "impression", length = 4000)
    private String impression;

    @Column(name = "reported_at")
    private Instant reportedAt;

    @Column(name = "reported_by")
    private UUID reportedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verifier_name", length = 200)
    private String verifierName;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "started_at")
    private java.time.Instant startedAt;

    @Column(name = "started_by")
    private UUID startedBy;

    @Column(name = "starter_name", length = 200)
    private String starterName;

    @Column(name = "technician_notes", columnDefinition = "TEXT")
    private String technicianNotes;

    @Column(name = "performer_name", length = 200)
    private String performerName;

    @Column(name = "reporter_name", length = 200)
    private String reporterName;

    @Column(name = "amended_at")
    private Instant amendedAt;
}

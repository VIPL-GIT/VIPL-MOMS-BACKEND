package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * The work done on one procedure order (for example a 12-lead ECG): performed, interpreted, verified by a different
 * clinician and released. Patient and order details are a snapshot taken when the order was placed.
 */
@Getter
@Setter
@Entity
@Table(name = "procedure_studies")
public class ProcedureStudy extends HospitalScopedEntity {

    @Column(name = "clinical_order_id", nullable = false, updatable = false)
    private UUID clinicalOrderId;
    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;
    @Column(name = "admission_id", updatable = false)
    private UUID admissionId;
    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;
    @Column(name = "patient_name", length = 200)
    private String patientName;
    @Column(name = "patient_uhid", length = 40)
    private String patientUhid;
    @Column(name = "order_number", nullable = false, length = 30, updatable = false)
    private String orderNumber;
    @Column(name = "service_id", nullable = false, updatable = false)
    private UUID serviceId;
    @Column(name = "service_code", length = 40)
    private String serviceCode;
    @Column(name = "service_name", nullable = false, length = 200)
    private String serviceName;
    @Column(name = "priority", nullable = false, length = 20)
    private String priority;
    @Column(name = "clinical_notes", length = 1000)
    private String clinicalNotes;
    @Column(name = "ordering_doctor_id")
    private UUID orderingDoctorId;
    @Column(name = "ordering_doctor_name", length = 200)
    private String orderingDoctorName;
    @Column(name = "ordered_at", nullable = false)
    private Instant orderedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProcedureStudyStatus status = ProcedureStudyStatus.ORDERED;

    @Column(name = "performed_at")
    private Instant performedAt;
    @Column(name = "performed_by")
    private UUID performedBy;
    @Column(name = "performed_by_name", length = 200)
    private String performedByName;
    @Column(name = "performed_notes", length = 2000)
    private String performedNotes;
    @Column(name = "findings", length = 4000)
    private String findings;
    @Column(name = "interpretation", length = 2000)
    private String interpretation;
    @Column(name = "reported_at")
    private Instant reportedAt;
    @Column(name = "reported_by")
    private UUID reportedBy;
    @Column(name = "reported_by_name", length = 200)
    private String reportedByName;
    @Column(name = "verified_at")
    private Instant verifiedAt;
    @Column(name = "verified_by")
    private UUID verifiedBy;
    @Column(name = "verified_by_name", length = 200)
    private String verifiedByName;
    @Column(name = "cancelled_at")
    private Instant cancelledAt;
    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;
}

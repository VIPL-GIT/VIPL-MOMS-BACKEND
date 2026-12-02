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
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;

/** Referral record. */
@Getter
@Setter
@Entity
@Table(name = "referrals")
public class Referral extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id", nullable = false, updatable = false)
    private Encounter encounter;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "referral_type", nullable = false)
    private ReferralType referralType;

    @Column(name = "to_department_id")
    private UUID toDepartmentId;

    @Column(name = "to_doctor_id")
    private UUID toDoctorId;

    @Column(name = "external_facility", length = 250)
    private String externalFacility;

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private OrderPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ReferralStatus status = ReferralStatus.OPEN;

    @Column(name = "referring_doctor_id")
    private UUID referringDoctorId;

    @Column(name = "referring_doctor_name", length = 200)
    private String referringDoctorName;

    @Column(name = "patient_name", length = 250)
    private String patientName;

    @Column(name = "patient_uhid", length = 60)
    private String patientUhid;

    @Column(name = "to_department_name", length = 200)
    private String toDepartmentName;

    @Column(name = "to_doctor_name", length = 200)
    private String toDoctorName;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "responded_by")
    private UUID respondedBy;

    @Column(name = "response_note", length = 1000)
    private String responseNote;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** The encounter in which the referred patient was seen (same hospital). */
    @Column(name = "seen_encounter_id")
    private UUID seenEncounterId;

    // ---------------------------------------------------------------- Phase 25: inpatient consultation requests

    @Column(name = "admission_id")
    private UUID admissionId;

    @Column(name = "requesting_department_id")
    private UUID requestingDepartmentId;

    @Column(name = "requesting_department_name", length = 200)
    private String requestingDepartmentName;

    @Column(name = "related_problem_id")
    private UUID relatedProblemId;

    @Column(name = "clinical_context", length = 2000)
    private String clinicalContext;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "assigned_by")
    private UUID assignedBy;

    @Column(name = "deferred_reason", length = 500)
    private String deferredReason;

    @Column(name = "consultation_started_at")
    private Instant consultationStartedAt;

    @Column(name = "consultation_findings", length = 4000)
    private String consultationFindings;

    @Column(name = "consultation_assessment", length = 4000)
    private String consultationAssessment;

    @Column(name = "consultation_recommendations", length = 4000)
    private String consultationRecommendations;

    @Column(name = "follow_up_instructions", length = 2000)
    private String followUpInstructions;

    @Column(name = "completed_by")
    private UUID completedBy;

    @Column(name = "completed_by_name", length = 200)
    private String completedByName;

    @Column(name = "closed_reason", length = 500)
    private String closedReason;

    @Column(name = "target_response_at")
    private Instant targetResponseAt;
}

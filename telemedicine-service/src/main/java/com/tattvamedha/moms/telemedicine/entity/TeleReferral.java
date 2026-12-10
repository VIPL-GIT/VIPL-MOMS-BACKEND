package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralMode;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralPriority;
import com.tattvamedha.moms.telemedicine.entity.enums.Specialty;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A spoke-to-hub teleconsultation referral. Owned by the organisation; visible to the referring spoke and to the hub
 * that currently holds it. Patient details are a snapshot taken at the spoke when the referral is made.
 */
@Getter
@Setter
@Entity
@Table(name = "tele_referrals")
public class TeleReferral extends TenantScopedEntity {

    @Column(name = "referral_number", nullable = false, updatable = false, length = 30)
    private String referralNumber;

    @Column(name = "from_hospital_id", nullable = false, updatable = false)
    private UUID fromHospitalId;

    @Column(name = "from_hospital_name", nullable = false, length = 250)
    private String fromHospitalName;

    @Column(name = "to_hospital_id", nullable = false)
    private UUID toHospitalId;

    @Column(name = "to_hospital_name", nullable = false, length = 250)
    private String toHospitalName;

    @Column(name = "first_to_hospital_id", nullable = false, updatable = false)
    private UUID firstToHospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "specialty", nullable = false)
    private Specialty specialty;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private ReferralPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false)
    private ReferralMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TeleReferralStatus status = TeleReferralStatus.REQUESTED;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_gender", length = 20)
    private String patientGender;

    @Column(name = "patient_date_of_birth")
    private LocalDate patientDateOfBirth;

    @Column(name = "patient_mobile", length = 15)
    private String patientMobile;

    @Column(name = "spoke_encounter_id")
    private UUID spokeEncounterId;

    @Column(name = "chief_complaint", nullable = false, length = 500)
    private String chiefComplaint;

    @Column(name = "history", length = 4000)
    private String history;

    @Column(name = "vitals", length = 1000)
    private String vitals;

    @Column(name = "provisional_diagnosis", length = 500)
    private String provisionalDiagnosis;

    @Column(name = "question", length = 1000)
    private String question;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_mode", nullable = false)
    private ConsentMode consentMode;

    @Column(name = "consent_recorded_at", nullable = false)
    private Instant consentRecordedAt;

    @Column(name = "referred_by_user_id")
    private UUID referredByUserId;

    @Column(name = "referred_by_staff_id")
    private UUID referredByStaffId;

    @Column(name = "referred_by_name", length = 200)
    private String referredByName;

    @Column(name = "assigned_doctor_id")
    private UUID assignedDoctorId;

    @Column(name = "assigned_doctor_name", length = 200)
    private String assignedDoctorName;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "escalation_count", nullable = false)
    private int escalationCount;

    @Column(name = "escalated_at")
    private Instant escalatedAt;

    @Column(name = "overdue_notified", nullable = false)
    private boolean overdueNotified;

    @Column(name = "session_id")
    private UUID sessionId;

    @Column(name = "assessment", length = 2000)
    private String assessment;

    @Column(name = "advice", length = 4000)
    private String advice;

    @Column(name = "suggested_medicines", length = 2000)
    private String suggestedMedicines;

    @Column(name = "investigations", length = 1000)
    private String investigations;

    @Column(name = "follow_up", length = 500)
    private String followUp;

    @Column(name = "transfer_recommended", nullable = false)
    private boolean transferRecommended;

    @Column(name = "advised_at")
    private Instant advisedAt;

    @Column(name = "decline_reason", length = 500)
    private String declineReason;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "closing_note", length = 500)
    private String closingNote;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_package", length = 40)
    private com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage;

    @Enumerated(EnumType.STRING)
    @Column(name = "pmjay_status", nullable = false, length = 20)
    private com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus pmjayStatus =
            com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.NOT_CHECKED;

    @Column(name = "pmjay_beneficiary_id", length = 30)
    private String pmjayBeneficiaryId;

    @Column(name = "pmjay_checked_at")
    private Instant pmjayCheckedAt;

    @Column(name = "pmjay_checked_by_name", length = 200)
    private String pmjayCheckedByName;

    /** Store-and-forward files sent with the referral (not removed), and how many the hub has not reviewed yet. */
    @Column(name = "attachment_count", nullable = false)
    private int attachmentCount;

    @Column(name = "unreviewed_count", nullable = false)
    private int unreviewedCount;

    /** The hub asked the referring facility for more information (open until the spoke answers). */
    @Column(name = "info_request", length = 1000)
    private String infoRequest;

    @Column(name = "info_requested_at")
    private Instant infoRequestedAt;

    @Column(name = "info_provided_at")
    private Instant infoProvidedAt;
}

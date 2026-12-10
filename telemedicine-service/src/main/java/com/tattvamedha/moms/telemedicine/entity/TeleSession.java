package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import com.tattvamedha.moms.telemedicine.entity.enums.VideoProviderType;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A teleconsultation: the video room of one TELECONSULTATION appointment. Patient and doctor names are display
 * snapshots taken from the appointment when the session is opened.
 */
@Getter
@Setter
@Entity
@Table(name = "tele_sessions")
public class TeleSession extends HospitalScopedEntity {

    @Column(name = "session_number", nullable = false, updatable = false, length = 30)
    private String sessionNumber;

    /** The appointment of a booked teleconsultation; NULL for a spoke-to-hub referral session. */
    @Column(name = "appointment_id", updatable = false)
    private UUID appointmentId;

    /** The spoke-to-hub referral this session belongs to (held at the hub, joined from the spoke). */
    @Column(name = "referral_id", updatable = false)
    private UUID referralId;

    @Column(name = "appointment_number", length = 30)
    private String appointmentNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_mobile", length = 10)
    private String patientMobile;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "scheduled_date", nullable = false)
    private LocalDate scheduledDate;

    @Column(name = "scheduled_start", nullable = false)
    private LocalTime scheduledStart;

    @Column(name = "scheduled_end")
    private LocalTime scheduledEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false)
    private SessionMode mode = SessionMode.VIDEO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SessionStatus status = SessionStatus.SCHEDULED;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, updatable = false)
    private VideoProviderType provider;

    @Column(name = "room_name", nullable = false, updatable = false, length = 80)
    private String roomName;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_mode")
    private ConsentMode consentMode;

    @Column(name = "consent_recorded_at")
    private Instant consentRecordedAt;

    @Column(name = "consent_recorded_by")
    private UUID consentRecordedBy;

    @Column(name = "doctor_joined_at")
    private Instant doctorJoinedAt;

    @Column(name = "patient_joined_at")
    private Instant patientJoinedAt;

    @Column(name = "assisted_joined_at")
    private Instant assistedJoinedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "end_note", length = 500)
    private String endNote;

    @Column(name = "cancelled_reason", length = 500)
    private String cancelledReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_package", length = 40)
    private com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage;
}

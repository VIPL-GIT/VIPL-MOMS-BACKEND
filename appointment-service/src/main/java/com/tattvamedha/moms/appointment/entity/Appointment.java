package com.tattvamedha.moms.appointment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;

/** An OPD appointment. Patient, doctor and schedule references are validated at booking time; the patient name / UHID / MRN and doctor name are stored as display snapshots. */
@Getter
@Setter
@Entity
@Table(name = "appointments")
public class Appointment extends HospitalScopedEntity {

    @Column(name = "appointment_number", nullable = false, updatable = false, length = 30)
    private String appointmentNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "patient_mrn", length = 30)
    private String patientMrn;

    @Column(name = "patient_mobile", length = 10)
    private String patientMobile;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "department_id", nullable = false)
    private UUID departmentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private DoctorSchedule schedule;

    @Column(name = "appointment_date", nullable = false)
    private LocalDate appointmentDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "slot_sequence", nullable = false)
    private Integer slotSequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "visit_type", nullable = false)
    private VisitType visitType;

    @Enumerated(EnumType.STRING)
    @Column(name = "booking_source", nullable = false)
    private BookingSource bookingSource;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private AppointmentPriority priority = AppointmentPriority.NORMAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AppointmentStatus status = AppointmentStatus.BOOKED;

    @Column(name = "reason_for_visit", length = 500)
    private String reasonForVisit;

    @Column(name = "token_number")
    private Integer tokenNumber;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    @Column(name = "consultation_started_at")
    private Instant consultationStartedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "rescheduled_from_id")
    private UUID rescheduledFromId;

    /** Where the patient should go: the room of the session this appointment was booked into. */
    @Column(name = "room_id")
    private UUID roomId;

    @Column(name = "location_label", length = 600)
    private String locationLabel;

    @Column(name = "rescheduled_to_id")
    private UUID rescheduledToId;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "consultation_service_id")
    private UUID consultationServiceId;

    @Column(name = "consultation_fee", precision = 12, scale = 2)
    private BigDecimal consultationFee;

    @Column(name = "charge_posted", nullable = false)
    private boolean chargePosted = false;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Column(name = "payment_status", length = 30)
    private String paymentStatus;

    @Column(name = "payment_intent_id")
    private UUID paymentIntentId;

    @Column(name = "payment_reference", length = 80)
    private String paymentReference;

    @Column(name = "booked_by_user_id")
    private UUID bookedByUserId;
}

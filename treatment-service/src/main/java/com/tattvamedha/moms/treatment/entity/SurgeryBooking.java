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
import com.tattvamedha.moms.treatment.entity.enums.AnaesthesiaType;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;

/** Operation-theatre booking. Theatre double-booking is prevented by a PostgreSQL exclusion constraint. */
@Getter
@Setter
@Entity
@Table(name = "surgery_bookings")
public class SurgeryBooking extends HospitalScopedEntity {

    @Column(name = "surgery_number", nullable = false, updatable = false, length = 30)
    private String surgeryNumber;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "patient_uhid", length = 30)
    private String patientUhid;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "admission_id")
    private UUID admissionId;

    @Column(name = "procedure_service_id", nullable = false)
    private UUID procedureServiceId;

    @Column(name = "procedure_name", nullable = false, length = 250)
    private String procedureName;

    @Column(name = "surgeon_id", nullable = false)
    private UUID surgeonId;

    @Column(name = "surgeon_name", nullable = false, length = 200)
    private String surgeonName;

    @Column(name = "anaesthetist_id")
    private UUID anaesthetistId;

    @Enumerated(EnumType.STRING)
    @Column(name = "anaesthesia_type", nullable = false)
    private AnaesthesiaType anaesthesiaType;

    @Column(name = "theatre_name", nullable = false, length = 100)
    private String theatreName;

    @Column(name = "scheduled_start", nullable = false)
    private Instant scheduledStart;

    @Column(name = "scheduled_end", nullable = false)
    private Instant scheduledEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SurgeryStatus status = SurgeryStatus.SCHEDULED;

    @Column(name = "consent_verified", nullable = false)
    private boolean consentVerified = false;

    @Column(name = "site_marked", nullable = false)
    private boolean siteMarked = false;

    @Column(name = "pre_op_checklist_complete", nullable = false)
    private boolean preOpChecklistComplete = false;

    @Column(name = "actual_start")
    private Instant actualStart;

    @Column(name = "actual_end")
    private Instant actualEnd;

    @Column(name = "operative_notes", columnDefinition = "TEXT")
    private String operativeNotes;

    @Column(name = "post_op_instructions", length = 2000)
    private String postOpInstructions;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "charge_posted", nullable = false)
    private boolean chargePosted = false;
}

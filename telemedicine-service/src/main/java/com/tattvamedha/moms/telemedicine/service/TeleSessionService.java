package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.client.AppointmentClient;
import com.tattvamedha.moms.telemedicine.client.AppointmentClient.AppointmentView;
import com.tattvamedha.moms.telemedicine.config.TelemedicineProperties;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.SessionEventResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.SessionResponse;
import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import com.tattvamedha.moms.telemedicine.entity.TeleSessionEvent;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.ParticipantRole;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import com.tattvamedha.moms.telemedicine.repository.TeleSessionEventRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleSessionRepository;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import com.tattvamedha.moms.telemedicine.video.VideoParticipant;
import com.tattvamedha.moms.telemedicine.video.VideoProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teleconsultation sessions for staff. A session belongs to exactly one TELECONSULTATION appointment and is created
 * on first use (opening it twice returns the same session). The clinical record itself (encounter, diagnosis,
 * e-prescription) stays in treatment-service: the consult room links to it.
 *
 * <p>Rules (Telemedicine Practice Guidelines 2020): the patient's consent is recorded before the consultation goes
 * live; a patient joining from the MOMS Patient app counts as patient-initiated (implied) consent. A health worker
 * assisting the patient at a facility may only join once consent is recorded.
 */
@Service
public class TeleSessionService {

    static final Set<String> OPEN_APPOINTMENT = Set.of("BOOKED", "CHECKED_IN", "IN_CONSULTATION");
    static final String TELECONSULTATION = "TELECONSULTATION";

    private final TeleSessionRepository sessions;
    private final TeleSessionEventRepository events;
    private final AppointmentClient appointments;
    private final VideoProvider video;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final TelemedicineProperties properties;
    private final Clock clock;
    private final ZoneId hospitalZone;

    public TeleSessionService(TeleSessionRepository sessions, TeleSessionEventRepository events,
                              AppointmentClient appointments, VideoProvider video, ScopeResolver scopes,
                              DocumentNumberService numbers, AuditPublisher audit, TelemedicineProperties properties,
                              Clock clock, @Value("${moms.hospital.default-zone:Asia/Kolkata}") String zone) {
        this.sessions = sessions;
        this.events = events;
        this.appointments = appointments;
        this.video = video;
        this.scopes = scopes;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.hospitalZone = ZoneId.of(zone);
    }

    // ------------------------------------------------------------------ staff

    @Transactional
    public SessionResponse open(UUID appointmentId, SessionMode mode) {
        Scope scope = scopes.hospitalScope();
        return SessionResponse.of(openFor(scope.tenantId(), scope.hospitalId(), appointmentId, mode, ParticipantRole.STAFF, null));
    }

    @Transactional(readOnly = true)
    public SessionResponse get(UUID id) {
        return SessionResponse.of(find(scopes.hospitalScope(), id));
    }

    @Transactional(readOnly = true)
    public SessionResponse byAppointment(UUID appointmentId) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = sessions.findByTenantIdAndAppointmentId(scope.tenantId(), appointmentId)
                .filter(x -> x.getHospitalId().equals(scope.hospitalId()))
                .orElseThrow(() -> new ResourceNotFoundException("TELE_SESSION_NOT_FOUND",
                        "No teleconsultation has been opened for this appointment yet."));
        return SessionResponse.of(s);
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> day(LocalDate date, UUID doctorId, SessionStatus status) {
        Scope scope = scopes.hospitalScope();
        LocalDate day = date == null ? LocalDate.now(clock.withZone(hospitalZone)) : date;
        return sessions.findDay(scope.tenantId(), scope.hospitalId(), day, doctorId, PageRequest.of(0, 500)).stream()
                .filter(s -> status == null || s.getStatus() == status)
                .map(SessionResponse::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionEventResponse> events(UUID id) {
        TeleSession s = find(scopes.hospitalScope(), id);
        return events.findBySessionIdOrderByOccurredAtAsc(s.getId()).stream().map(SessionEventResponse::of).toList();
    }

    @Transactional
    public SessionResponse recordConsent(UUID id, ConsentMode mode) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        requireOpen(s);
        if (mode == ConsentMode.PATIENT_INITIATED) {
            throw new BusinessRuleException("CONSENT_MODE_NOT_ALLOWED",
                    "Patient-initiated consent is recorded automatically when the patient joins from the app.");
        }
        s.setConsentMode(mode);
        s.setConsentRecordedAt(clock.instant());
        s.setConsentRecordedBy(scope.actor().userId());
        log(s, "CONSENT_RECORDED", ParticipantRole.STAFF, scope.actor(), mode.name());
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.CLINICAL_ACTION, "TELECONSULT_CONSENT_RECORDED",
                "TeleSession", s.getId(), s.getPatientId(), "Teleconsultation consent recorded (" + mode + ")");
        return SessionResponse.of(s);
    }

    /** A staff member enters the room: the consulting doctor (moderator) or a health worker with the patient. */
    @Transactional
    public JoinTicket staffJoin(UUID id, ParticipantRole requested, Boolean audioOnly) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        ParticipantRole role = requested == null ? ParticipantRole.DOCTOR : requested;
        if (role == ParticipantRole.DOCTOR) {
            requireTreatingDoctor(scope.actor(), s);
        }
        return admit(s, role, scope.actor(), audioOnly);
    }

    /**
     * Admits a staff member whose right to this session the caller has already checked (own hospital, or the spoke
     * of a referral). DOCTOR is the moderator; ASSISTANT is the health worker with the patient (needs consent).
     */
    JoinTicket admit(TeleSession s, ParticipantRole role, CurrentActor actor, Boolean audioOnly) {
        requireOpen(s);
        Instant now = clock.instant();
        if (role == ParticipantRole.DOCTOR) {
            s.setDoctorJoinedAt(now);
        } else if (role == ParticipantRole.ASSISTANT) {
            if (s.getConsentMode() == null) {
                throw new BusinessRuleException("CONSENT_REQUIRED",
                        "Record the patient's consent for the teleconsultation before joining.");
            }
            s.setAssistedJoinedAt(now);
        } else {
            throw new BusinessRuleException("ROLE_NOT_ALLOWED", "Staff join as DOCTOR or ASSISTANT.");
        }
        advance(s, now);
        log(s, "JOINED", role, actor, null);
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.CLINICAL_ACCESS, "TELECONSULT_JOINED",
                "TeleSession", s.getId(), s.getPatientId(), "Joined teleconsultation as " + role);
        boolean audio = audioOnly != null ? audioOnly : s.getMode() == SessionMode.AUDIO;
        String name = role == ParticipantRole.DOCTOR ? doctorDisplayName(s.getDoctorName())
                : ActorResolver.currentDisplayName() + " (with patient)";
        return video.join(s.getRoomName(), new VideoParticipant(actor.userId(), name, null, role == ParticipantRole.DOCTOR), audio);
    }

    /** The video room of a LIVE spoke-to-hub referral, held at the hub; consent was recorded at the spoke. */
    TeleSession openForReferral(UUID tenantId, UUID hubHospitalId, UUID referralId, String referralNumber, UUID patientId,
                                String patientName, String patientUhid, UUID doctorId, String doctorName,
                                ConsentMode consent, Instant consentAt) {
        TeleSession s = new TeleSession();
        s.setTenantId(tenantId);
        s.setHospitalId(hubHospitalId);
        s.setSessionNumber(numbers.next(tenantId, hubHospitalId, "TC"));
        s.setReferralId(referralId);
        s.setAppointmentNumber(referralNumber);
        s.setPatientId(patientId);
        s.setPatientName(patientName);
        s.setPatientUhid(patientUhid);
        s.setDoctorId(doctorId);
        s.setDoctorName(doctorName);
        var local = java.time.ZonedDateTime.now(clock.withZone(hospitalZone));
        s.setScheduledDate(local.toLocalDate());
        s.setScheduledStart(local.toLocalTime().withNano(0));
        s.setMode(SessionMode.VIDEO);
        s.setProvider(video.type());
        s.setRoomName(video.newRoomName());
        s.setConsentMode(consent);
        s.setConsentRecordedAt(consentAt);
        s = sessions.saveAndFlush(s);
        log(s, "OPENED", ParticipantRole.DOCTOR, ActorResolver.currentOptional().orElse(null), "Referral " + referralNumber);
        return s;
    }

    /** Ends a referral's session when the advice is given (no-op when it is already closed). */
    void closeQuietly(TeleSession s, String note) {
        if (s != null && s.getStatus().open()) {
            s.setStatus(SessionStatus.ENDED);
            s.setEndedAt(clock.instant());
            s.setEndNote(note);
            log(s, "ENDED", ParticipantRole.SYSTEM, ActorResolver.currentOptional().orElse(null), note);
        }
    }

    @Transactional
    public SessionResponse changeMode(UUID id, SessionMode mode) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        requireOpen(s);
        if (s.getMode() != mode) {
            s.setMode(mode);
            log(s, "MODE_CHANGED", ParticipantRole.STAFF, scope.actor(), mode.name());
        }
        return SessionResponse.of(s);
    }

    /** Tags the consultation with its Ayushman Arogya Mandir service package (also after it has ended, for reporting). */
    @Transactional
    public SessionResponse tagServicePackage(UUID id, com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        if (s.getStatus() == SessionStatus.CANCELLED) {
            throw new InvalidStateTransitionException("SESSION_CANCELLED", "This teleconsultation was cancelled.");
        }
        if (s.getServicePackage() != servicePackage) {
            s.setServicePackage(servicePackage);
            log(s, "SERVICE_PACKAGE_TAGGED", ParticipantRole.STAFF, scope.actor(), servicePackage == null ? "cleared" : servicePackage.name());
        }
        return SessionResponse.of(s);
    }

    @Transactional
    public SessionResponse end(UUID id, String note) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        requireOpen(s);
        requireTreatingDoctor(scope.actor(), s);
        s.setStatus(SessionStatus.ENDED);
        s.setEndedAt(clock.instant());
        s.setEndNote(blankToNull(note));
        log(s, "ENDED", ParticipantRole.DOCTOR, scope.actor(), s.getEndNote());
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.CLINICAL_ACTION, "TELECONSULT_ENDED",
                "TeleSession", s.getId(), s.getPatientId(), "Teleconsultation ended");
        return SessionResponse.of(s);
    }

    @Transactional
    public SessionResponse cancel(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        TeleSession s = find(scope, id);
        requireOpen(s);
        if (s.getStatus() == SessionStatus.LIVE) {
            throw new InvalidStateTransitionException("TELE_SESSION_LIVE", "The consultation is in progress: end it instead.");
        }
        s.setStatus(SessionStatus.CANCELLED);
        s.setCancelledReason(reason.trim());
        s.setEndedAt(clock.instant());
        log(s, "CANCELLED", ParticipantRole.STAFF, scope.actor(), s.getCancelledReason());
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.CLINICAL_ACTION, "TELECONSULT_CANCELLED",
                "TeleSession", s.getId(), s.getPatientId(), "Teleconsultation cancelled");
        return SessionResponse.of(s);
    }

    // ------------------------------------------------------------------ shared with the patient app

    /**
     * Returns the appointment's session, creating it when needed. The appointment must be a TELECONSULTATION that is
     * still open. A cancelled session of a still-open appointment is reopened (the appointment was restored).
     */
    TeleSession openFor(UUID tenantId, UUID hospitalId, UUID appointmentId, SessionMode mode, ParticipantRole by,
                        java.util.function.Consumer<AppointmentView> check) {
        var existing = sessions.findByTenantIdAndAppointmentId(tenantId, appointmentId);
        if (existing.isPresent() && existing.get().getStatus().open()) {
            TeleSession s = existing.get();
            if (!s.getHospitalId().equals(hospitalId)) {
                throw new ResourceNotFoundException("Appointment");
            }
            return s;
        }
        AppointmentView a = appointments.get(tenantId, hospitalId, appointmentId);
        if (a.hospitalId() != null && !a.hospitalId().equals(hospitalId)) {
            throw new ResourceNotFoundException("Appointment");
        }
        if (check != null) {
            check.accept(a);
        }
        if (!TELECONSULTATION.equals(a.visitType())) {
            throw new BusinessRuleException("NOT_A_TELECONSULTATION",
                    "This appointment is not a teleconsultation. Book it with visit type Teleconsultation.");
        }
        if (!OPEN_APPOINTMENT.contains(a.status())) {
            throw new BusinessRuleException("APPOINTMENT_NOT_OPEN", "This appointment is " + friendly(a.status()) + ".");
        }
        if (existing.isPresent()) {
            TeleSession s = existing.get();
            if (s.getStatus() == SessionStatus.ENDED) {
                throw new InvalidStateTransitionException("TELE_SESSION_ENDED", "This teleconsultation has already ended.");
            }
            s.setStatus(SessionStatus.SCHEDULED);
            s.setCancelledReason(null);
            s.setEndedAt(null);
            log(s, "REOPENED", by, ActorResolver.currentOptional().orElse(null), null);
            return s;
        }
        TeleSession s = new TeleSession();
        s.setTenantId(tenantId);
        s.setHospitalId(hospitalId);
        s.setSessionNumber(numbers.next(tenantId, hospitalId, "TC"));
        s.setAppointmentId(a.id());
        s.setAppointmentNumber(a.appointmentNumber());
        s.setPatientId(a.patientId());
        s.setPatientName(a.patientName());
        s.setPatientUhid(a.patientUhid());
        s.setPatientMobile(a.patientMobile());
        s.setDoctorId(a.doctorId());
        s.setDoctorName(a.doctorName());
        s.setDepartmentId(a.departmentId());
        s.setScheduledDate(a.appointmentDate());
        s.setScheduledStart(a.startTime());
        s.setScheduledEnd(a.endTime());
        s.setMode(mode == null ? SessionMode.VIDEO : mode);
        s.setProvider(video.type());
        s.setRoomName(video.newRoomName());
        s = sessions.saveAndFlush(s);
        log(s, "OPENED", by, ActorResolver.currentOptional().orElse(null), null);
        audit.record(tenantId, hospitalId, AuditCategory.CLINICAL_ACTION, "TELECONSULT_OPENED", "TeleSession", s.getId(),
                s.getPatientId(), "Teleconsultation opened for appointment " + a.appointmentNumber());
        return s;
    }

    /** SCHEDULED -> WAITING when one side is in; -> LIVE when the doctor and the patient side are both in. */
    static void advance(TeleSession s, Instant now) {
        boolean doctor = s.getDoctorJoinedAt() != null;
        boolean patientSide = s.getPatientJoinedAt() != null || s.getAssistedJoinedAt() != null;
        if (doctor && patientSide && s.getConsentMode() != null) {
            if (s.getStatus() != SessionStatus.LIVE) {
                s.setStatus(SessionStatus.LIVE);
            }
            if (s.getStartedAt() == null) {
                s.setStartedAt(now);
            }
        } else if (s.getStatus() == SessionStatus.SCHEDULED) {
            s.setStatus(SessionStatus.WAITING);
        }
    }

    void log(TeleSession s, String type, ParticipantRole role, CurrentActor actor, String note) {
        TeleSessionEvent e = new TeleSessionEvent();
        e.setSessionId(s.getId());
        e.setEventType(type);
        e.setActorRole(role);
        e.setActorUserId(actor == null ? null : actor.userId());
        e.setActorName(actor == null ? "system" : truncate(ActorResolver.currentDisplayName(), 200));
        e.setNote(truncate(note, 500));
        e.setOccurredAt(clock.instant());
        events.save(e);
    }

    static void requireOpen(TeleSession s) {
        if (!s.getStatus().open()) {
            throw new InvalidStateTransitionException("TELE_SESSION_CLOSED",
                    "This teleconsultation is " + s.getStatus().name().toLowerCase() + ".");
        }
    }

    private static void requireTreatingDoctor(CurrentActor actor, TeleSession s) {
        if (actor.staffId() != null && actor.staffId().equals(s.getDoctorId())) {
            return;
        }
        if (actor.has("appointment.manage")) {
            return;
        }
        throw new ScopeViolationException("NOT_TREATING_DOCTOR", "Only the assigned doctor can conduct this teleconsultation.");
    }

    private TeleSession find(Scope scope, UUID id) {
        return sessions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Teleconsultation"));
    }

    ZoneId hospitalZone() {
        return hospitalZone;
    }

    TelemedicineProperties properties() {
        return properties;
    }

    static String doctorDisplayName(String name) {
        if (name == null || name.isBlank()) {
            return "Doctor";
        }
        return name.regionMatches(true, 0, "Dr", 0, 2) ? name : "Dr. " + name;
    }

    private static String friendly(String status) {
        return status == null ? "not open" : status.toLowerCase().replace('_', ' ');
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}

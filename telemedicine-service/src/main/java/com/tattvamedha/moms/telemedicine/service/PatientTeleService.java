package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.PatientSessionResponse;
import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.ParticipantRole;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import com.tattvamedha.moms.telemedicine.repository.TeleSessionRepository;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import com.tattvamedha.moms.telemedicine.video.VideoParticipant;
import com.tattvamedha.moms.telemedicine.video.VideoProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teleconsultations seen from the MOMS Patient app. Every call is limited to patients linked to the signed-in app
 * account ({@link PatientSelfAccess}). The patient may enter the room from a short time before the appointment
 * until the session ends; joining is patient-initiated consent.
 */
@Service
public class PatientTeleService {

    private final TeleSessionService core;
    private final TeleSessionRepository sessions;
    private final PatientSelfAccess access;
    private final ScopeResolver scopes;
    private final VideoProvider video;
    private final AuditPublisher audit;
    private final Clock clock;

    public PatientTeleService(TeleSessionService core, TeleSessionRepository sessions, PatientSelfAccess access,
                              ScopeResolver scopes, VideoProvider video, AuditPublisher audit, Clock clock) {
        this.core = core;
        this.sessions = sessions;
        this.access = access;
        this.scopes = scopes;
        this.video = video;
        this.audit = audit;
        this.clock = clock;
    }

    /** Recent and upcoming teleconsultations of the account's patients (or of one of them). */
    @Transactional(readOnly = true)
    public List<PatientSessionResponse> mine(UUID patientId) {
        LocalDate from = LocalDate.now(clock.withZone(core.hospitalZone())).minusDays(30);
        List<PatientSessionResponse> out = new ArrayList<>();
        for (PatientSelfAccess.Link link : access.select(patientId)) {
            sessions.findForPatient(link.tenantId(), link.patientId(), from, PageRequest.of(0, 50))
                    .forEach(s -> out.add(view(s)));
        }
        out.sort(Comparator.comparing(PatientSessionResponse::scheduledDate).reversed()
                .thenComparing(PatientSessionResponse::scheduledStart, Comparator.reverseOrder()));
        return out;
    }

    /** The session of one of the patient's appointments, opened on first use. */
    @Transactional
    public PatientSessionResponse forAppointment(UUID hospitalId, UUID appointmentId) {
        return view(resolve(hospitalId, appointmentId));
    }

    @Transactional
    public JoinTicket join(UUID hospitalId, UUID appointmentId) {
        TeleSession s = resolve(hospitalId, appointmentId);
        TeleSessionService.requireOpen(s);
        Instant now = clock.instant();
        Instant opens = joinOpensAt(s);
        if (now.isBefore(opens)) {
            throw new BusinessRuleException("TELE_SESSION_NOT_YET_OPEN",
                    "You can join from " + core.properties().patientEarlyJoinMinutes() + " minutes before your appointment time.");
        }
        if (s.getConsentMode() == null) {
            s.setConsentMode(ConsentMode.PATIENT_INITIATED);
            s.setConsentRecordedAt(now);
            s.setConsentRecordedBy(ActorResolver.currentUserIdOrNull());
            core.log(s, "CONSENT_RECORDED", ParticipantRole.PATIENT, ActorResolver.currentOptional().orElse(null),
                    ConsentMode.PATIENT_INITIATED.name());
        }
        s.setPatientJoinedAt(now);
        TeleSessionService.advance(s, now);
        core.log(s, "JOINED", ParticipantRole.PATIENT, ActorResolver.currentOptional().orElse(null), null);
        audit.record(s.getTenantId(), s.getHospitalId(), AuditCategory.CLINICAL_ACCESS, "TELECONSULT_PATIENT_JOINED",
                "TeleSession", s.getId(), s.getPatientId(), "Patient joined teleconsultation from the MOMS Patient app");
        return video.join(s.getRoomName(), new VideoParticipant(ActorResolver.currentUserIdOrNull(), s.getPatientName(),
                null, false), s.getMode() == SessionMode.AUDIO);
    }

    private TeleSession resolve(UUID hospitalId, UUID appointmentId) {
        UUID tenantId = scopes.tenantOfHospital(hospitalId);
        var existing = sessions.findByTenantIdAndAppointmentId(tenantId, appointmentId);
        if (existing.isPresent() && existing.get().getHospitalId().equals(hospitalId)) {
            requireLinked(existing.get().getPatientId(), tenantId);
            if (existing.get().getStatus() != SessionStatus.CANCELLED) {
                return existing.get();
            }
        }
        return scopes.asPatientApp(hospitalId, () -> core.openFor(tenantId, hospitalId, appointmentId, null,
                ParticipantRole.PATIENT, a -> requireLinked(a.patientId(), tenantId)));
    }

    private void requireLinked(UUID patientId, UUID tenantId) {
        PatientSelfAccess.Link link;
        try {
            link = access.require(patientId);
        } catch (RuntimeException e) {
            throw new ResourceNotFoundException("Appointment");
        }
        if (!link.tenantId().equals(tenantId)) {
            throw new ResourceNotFoundException("Appointment");
        }
    }

    private Instant joinOpensAt(TeleSession s) {
        return s.getScheduledDate().atTime(s.getScheduledStart()).atZone(core.hospitalZone()).toInstant()
                .minusSeconds(core.properties().patientEarlyJoinMinutes() * 60L);
    }

    private PatientSessionResponse view(TeleSession s) {
        Instant opens = joinOpensAt(s);
        boolean canJoin = s.getStatus().open() && !clock.instant().isBefore(opens);
        boolean doctorIn = s.getDoctorJoinedAt() != null && s.getStatus().open();
        return new PatientSessionResponse(s.getId(), s.getHospitalId(), s.getSessionNumber(), s.getAppointmentId(),
                s.getAppointmentNumber(), s.getPatientId(), s.getPatientName(),
                TeleSessionService.doctorDisplayName(s.getDoctorName()), s.getScheduledDate(), s.getScheduledStart(),
                s.getMode(), s.getStatus(), doctorIn, canJoin, opens);
    }
}

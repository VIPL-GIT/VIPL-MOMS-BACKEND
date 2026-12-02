package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.CareTeamClient;
import com.tattvamedha.moms.treatment.client.CareTeamClient.Access;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OpenEncounterRequest;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.Referral;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;
import com.tattvamedha.moms.treatment.repository.AdmissionProblemRepository;
import com.tattvamedha.moms.treatment.repository.EncounterRepository;
import com.tattvamedha.moms.treatment.repository.ReferralRepository;
import com.tattvamedha.moms.treatment.service.EncounterService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 25: inpatient specialist consultations. A care-team doctor asks a department (and optionally a named doctor of
 * it) for an opinion on the same admission; no OPD appointment is created. Accepting adds the specialist to the care
 * team; starting opens the specialist's own inpatient encounter on the admission (orders, prescriptions and diagnoses
 * keep the specialist as author); completing records the structured note, notifies the requester and the attending
 * doctor, and leaves the specialist follow-up access for the hospital's window. Every transition is an event; the
 * request is never deleted, and reassignment keeps the earlier doctor in the history.
 *
 * <pre>
 *   OPEN (requested) -> ACCEPTED -> IN_CONSULTATION -> COMPLETED
 *        |                 |  \-> DEFERRED -> ACCEPTED / IN_CONSULTATION
 *        |-> DECLINED      |-> CANCELLED (requester / attending)
 *        |-> CANCELLED     \-> CLOSED (patient discharged)
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsultationService {

    public static final String ASSIGN = "treatment.referral.assign";
    private static final List<String> DOCTORS = List.of("DOCTOR");
    private static final Set<ReferralStatus> OPEN_STATES = EnumSet.of(ReferralStatus.OPEN, ReferralStatus.ACCEPTED,
            ReferralStatus.IN_CONSULTATION, ReferralStatus.DEFERRED);

    private final ReferralRepository referrals;
    private final EncounterRepository encounters;
    private final AdmissionProblemRepository problems;
    private final EncounterService encounterService;
    private final InpatientAccess access;
    private final CareTeamClient careTeam;
    private final ConsultationPolicyService policies;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final ChargePublisher charges;
    private final JdbcTemplate jdbc;

    @Autowired(required = false)
    private NotificationPublisher alerts;

    // ------------------------------------------------------------------ requests and views

    public record ConsultationRequest(UUID toDepartmentId, UUID toDoctorId, String reason, String clinicalContext,
                                      UUID relatedProblemId, OrderPriority priority) {
    }

    public record CompleteRequest(String findings, String assessment, String recommendations, String followUpInstructions,
                                  UUID consultationServiceId) {
    }

    public record Event(String event, String fromStatus, String toStatus, String fromDoctorName, String toDoctorName, String note,
                        String actorName, Instant occurredAt) {
    }

    public record Consultation(UUID id, UUID admissionId, UUID patientId, String patientName, String patientUhid, String admissionNumber,
                               String wardName, String bedNumber, UUID requestingDoctorId, String requestingDoctorName,
                               UUID requestingDepartmentId, String requestingDepartmentName, UUID toDepartmentId, String toDepartmentName,
                               UUID toDoctorId, String toDoctorName, String reason, String clinicalContext, UUID relatedProblemId,
                               String relatedProblem, OrderPriority priority, ReferralStatus status, Instant requestedAt,
                               Instant targetResponseAt, boolean overdue, Instant respondedAt, String responseNote, String deferredReason,
                               Instant consultationStartedAt, UUID consultationEncounterId, String findings, String assessment,
                               String recommendations, String followUpInstructions, Instant completedAt, String completedByName,
                               String closedReason, List<Event> events, List<String> actions) {
    }

    // ------------------------------------------------------------------ request

    @Transactional
    public Consultation request(UUID admissionId, ConsultationRequest r) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        Access a = access.requireWrite(scope, admissionId);
        if (actor.staffId() == null || !actor.has("treatment.order.create")) {
            throw new ScopeViolationException("ACCESS_DENIED", "Only a doctor can request a specialist consultation.");
        }
        if (r == null || r.toDepartmentId() == null || blank(r.reason())) {
            throw new BusinessRuleException("CONSULTATION_DETAILS_REQUIRED", "Choose the specialty and say why the opinion is needed.");
        }
        var department = references.activeDepartment(scope, r.toDepartmentId());
        String doctorName = null;
        if (r.toDoctorId() != null) {
            if (r.toDoctorId().equals(actor.staffId())) {
                throw new BusinessRuleException("CONSULTATION_TO_SELF", "You cannot request a consultation from yourself.");
            }
            // Only doctors assigned to the receiving department at this hospital (no fallback to other specialists).
            doctorName = references.clinician(scope, r.toDoctorId(), r.toDepartmentId(), DOCTORS).displayName();
        }
        if (r.relatedProblemId() != null) {
            problems.findByIdAndTenantIdAndHospitalId(r.relatedProblemId(), scope.tenantId(), scope.hospitalId())
                    .filter(p -> p.getAdmissionId().equals(admissionId))
                    .orElseThrow(() -> new BusinessRuleException("PROBLEM_NOT_ON_ADMISSION", "That problem is not on this admission."));
        }
        Encounter context = contextEncounter(scope, admissionId, actor.staffId());
        var requester = references.clinician(scope, actor.staffId(), null, DOCTORS);
        Referral ref = new Referral();
        ref.setTenantId(scope.tenantId());
        ref.setHospitalId(scope.hospitalId());
        ref.setEncounter(context);
        ref.setPatientId(a.patientId());
        ref.setReferralType(ReferralType.INTERNAL);
        ref.setToDepartmentId(r.toDepartmentId());
        ref.setToDepartmentName(department == null ? null : department.name());
        ref.setToDoctorId(r.toDoctorId());
        ref.setToDoctorName(doctorName);
        ref.setReason(r.reason().trim());
        ref.setClinicalContext(blank(r.clinicalContext()) ? null : r.clinicalContext().trim());
        ref.setRelatedProblemId(r.relatedProblemId());
        ref.setPriority(r.priority() == null ? OrderPriority.ROUTINE : r.priority());
        ref.setStatus(ReferralStatus.OPEN);
        ref.setReferringDoctorId(actor.staffId());
        ref.setReferringDoctorName(requester.displayName());
        ref.setRequestingDepartmentId(context.getDepartmentId());
        ref.setRequestingDepartmentName(context.getDepartmentName());
        ref.setPatientName(context.getPatientName());
        ref.setPatientUhid(context.getPatientUhid());
        ref.setAdmissionId(admissionId);
        ref.setTargetResponseAt(policies.effective(scope.tenantId(), scope.hospitalId()).target(ref.getPriority(), Instant.now()));
        if (r.toDoctorId() != null) {
            ref.setAssignedAt(Instant.now());
            ref.setAssignedBy(actor.staffId());
        }
        referrals.saveAndFlush(ref);
        event(scope, ref, "REQUESTED", null, ReferralStatus.OPEN, null, ref.getToDoctorId(), ref.getToDoctorName(), ref.getReason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CONSULTATION_REQUESTED", "Referral",
                ref.getId(), ref.getPatientId(), ref.getToDepartmentName() + " " + ref.getPriority());
        notify(scope, ref, ref.getToDoctorId() != null ? List.of(ref.getToDoctorId()) : List.of(), "consultation-requested");
        log.info("Consultation requested referralId={} admissionId={} priority={}", ref.getId(), admissionId, ref.getPriority());
        return view(scope, ref, true);
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public Consultation assign(UUID id, UUID doctorId, String note) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (!EnumSet.of(ReferralStatus.OPEN, ReferralStatus.ACCEPTED, ReferralStatus.DEFERRED).contains(r.getStatus())) {
            throw transition(r, "reassigned");
        }
        CurrentActor actor = scope.actor();
        boolean requester = actor.staffId() != null && actor.staffId().equals(r.getReferringDoctorId());
        boolean attending = attending(scope, r);
        if (!requester && !attending && !actor.has(ASSIGN) && !actor.has(InpatientAccess.OVERRIDE)) {
            throw new ScopeViolationException("CONSULTATION_ASSIGN_NOT_ALLOWED",
                    "Only the requesting doctor, the attending doctor or a department head can assign this consultation.");
        }
        if (doctorId == null) {
            throw new BusinessRuleException("DOCTOR_REQUIRED", "Choose the specialist.");
        }
        if (doctorId.equals(r.getToDoctorId())) {
            throw new BusinessRuleException("CONSULTATION_ALREADY_ASSIGNED", "The consultation is already assigned to this doctor.");
        }
        String name = references.clinician(scope, doctorId, r.getToDepartmentId(), DOCTORS).displayName();
        UUID fromId = r.getToDoctorId();
        String fromName = r.getToDoctorName();
        ReferralStatus from = r.getStatus();
        if (from == ReferralStatus.ACCEPTED || from == ReferralStatus.DEFERRED) {
            // The previous specialist's care-team access ends; the new one accepts again.
            careTeam.consultantDone(scope, r.getAdmissionId(), r.getId(), 0, "Consultation reassigned to " + name);
        }
        r.setToDoctorId(doctorId);
        r.setToDoctorName(name);
        r.setAssignedAt(Instant.now());
        r.setAssignedBy(actor.staffId());
        r.setStatus(ReferralStatus.OPEN);
        r.setRespondedAt(null);
        r.setRespondedBy(null);
        referrals.saveAndFlush(r);
        event(scope, r, fromId == null ? "ASSIGNED" : "REASSIGNED", from, ReferralStatus.OPEN, fromId, doctorId, name, note, fromName);
        notify(scope, r, List.of(doctorId), "consultation-assigned");
        return view(scope, r, true);
    }

    @Transactional
    public Consultation accept(UUID id, String note) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (r.getStatus() != ReferralStatus.OPEN) {
            throw transition(r, "accepted");
        }
        CurrentActor actor = scope.actor();
        requireReceiver(scope, r);
        if (r.getToDoctorId() == null) {
            r.setToDoctorId(actor.staffId());
            r.setToDoctorName(references.clinician(scope, actor.staffId(), r.getToDepartmentId(), DOCTORS).displayName());
            r.setAssignedAt(Instant.now());
            r.setAssignedBy(actor.staffId());
        }
        careTeam.addConsultant(scope, r.getAdmissionId(), r.getId(), r.getToDoctorId(), r.getToDepartmentId(), r.getToDepartmentName(),
                "Consultation: " + r.getReason());
        r.setStatus(ReferralStatus.ACCEPTED);
        r.setRespondedAt(Instant.now());
        r.setRespondedBy(actor.staffId());
        r.setResponseNote(blank(note) ? null : note.trim());
        referrals.saveAndFlush(r);
        event(scope, r, "ACCEPTED", ReferralStatus.OPEN, ReferralStatus.ACCEPTED, null, null, null, r.getResponseNote());
        notify(scope, r, requesterAndAttending(scope, r), "consultation-accepted");
        return view(scope, r, true);
    }

    @Transactional
    public Consultation decline(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (r.getStatus() != ReferralStatus.OPEN) {
            throw transition(r, "declined");
        }
        requireReceiver(scope, r);
        if (blank(reason)) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why, so the requesting doctor can act on it.");
        }
        r.setStatus(ReferralStatus.DECLINED);
        r.setRespondedAt(Instant.now());
        r.setRespondedBy(scope.actor().staffId());
        r.setResponseNote(reason.trim());
        referrals.saveAndFlush(r);
        event(scope, r, "DECLINED", ReferralStatus.OPEN, ReferralStatus.DECLINED, null, null, null, reason.trim());
        notify(scope, r, requesterAndAttending(scope, r), "consultation-declined");
        return view(scope, r, true);
    }

    @Transactional
    public Consultation defer(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (r.getStatus() != ReferralStatus.ACCEPTED) {
            throw transition(r, "deferred");
        }
        requireAssignedSpecialist(scope, r);
        if (blank(reason)) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the consultation is deferred.");
        }
        r.setStatus(ReferralStatus.DEFERRED);
        r.setDeferredReason(reason.trim());
        referrals.saveAndFlush(r);
        event(scope, r, "DEFERRED", ReferralStatus.ACCEPTED, ReferralStatus.DEFERRED, null, null, null, reason.trim());
        notify(scope, r, requesterAndAttending(scope, r), "consultation-deferred");
        return view(scope, r, true);
    }

    /** Opens (or returns) the specialist's own inpatient encounter for this request. No OPD appointment is involved. */
    @Transactional
    public Consultation start(UUID id) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (r.getStatus() == ReferralStatus.IN_CONSULTATION) {
            return view(scope, r, true);
        }
        if (r.getStatus() != ReferralStatus.ACCEPTED && r.getStatus() != ReferralStatus.DEFERRED) {
            throw transition(r, "started");
        }
        requireAssignedSpecialist(scope, r);
        ReferralStatus from = r.getStatus();
        List<UUID> existing = jdbc.queryForList("SELECT id FROM encounters WHERE referral_id = ?", UUID.class, r.getId());
        UUID encounterId;
        if (existing.isEmpty()) {
            var opened = encounterService.open(new OpenEncounterRequest(r.getPatientId(), EncounterType.IPD, null, r.getAdmissionId(),
                    r.getToDepartmentId(), r.getToDoctorId(), "Consultation: " + truncate(r.getReason(), 980)));
            Encounter e = encounters.findByIdAndTenantIdAndHospitalId(opened.id(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            e.setReferralId(r.getId());
            encounters.saveAndFlush(e);
            encounterId = e.getId();
        } else {
            encounterId = existing.get(0);
        }
        r.setSeenEncounterId(encounterId);
        r.setStatus(ReferralStatus.IN_CONSULTATION);
        r.setConsultationStartedAt(Instant.now());
        referrals.saveAndFlush(r);
        event(scope, r, "STARTED", from, ReferralStatus.IN_CONSULTATION, null, null, null, null);
        return view(scope, r, true);
    }

    @Transactional
    public Consultation complete(UUID id, CompleteRequest in) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (r.getStatus() != ReferralStatus.IN_CONSULTATION) {
            throw transition(r, "completed");
        }
        requireAssignedSpecialist(scope, r);
        if (in == null || blank(in.findings()) || blank(in.recommendations())) {
            throw new BusinessRuleException("CONSULTATION_NOTE_REQUIRED", "Record your findings and recommendations.");
        }
        Instant now = Instant.now();
        r.setConsultationFindings(truncate(in.findings().trim(), 4000));
        r.setConsultationAssessment(blank(in.assessment()) ? null : truncate(in.assessment().trim(), 4000));
        r.setConsultationRecommendations(truncate(in.recommendations().trim(), 4000));
        r.setFollowUpInstructions(blank(in.followUpInstructions()) ? null : truncate(in.followUpInstructions().trim(), 2000));
        r.setStatus(ReferralStatus.COMPLETED);
        r.setCompletedAt(now);
        r.setCompletedBy(scope.actor().staffId());
        r.setCompletedByName(ActorResolver.currentDisplayName());
        Encounter e = r.getSeenEncounterId() == null ? null
                : encounters.findByIdAndTenantIdAndHospitalId(r.getSeenEncounterId(), scope.tenantId(), scope.hospitalId()).orElse(null);
        if (e != null && e.getStatus() == EncounterStatus.IN_PROGRESS) {
            e.setExaminationNotes(r.getConsultationFindings());
            e.setClinicalNotes(r.getConsultationRecommendations());
            e.setFollowUpInstructions(r.getFollowUpInstructions());
            e.setStatus(EncounterStatus.COMPLETED);
            e.setCompletedAt(now);
            encounters.saveAndFlush(e);
        }
        referrals.saveAndFlush(r);
        if (in.consultationServiceId() != null) {
            chargeConsultation(scope, r, e, in.consultationServiceId());
        }
        long followUp = policies.effective(scope.tenantId(), scope.hospitalId()).followUpAccessHours();
        careTeam.consultantDone(scope, r.getAdmissionId(), r.getId(), followUp, "Consultation completed");
        event(scope, r, "COMPLETED", ReferralStatus.IN_CONSULTATION, ReferralStatus.COMPLETED, null, null, null, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CONSULTATION_COMPLETED", "Referral",
                r.getId(), r.getPatientId(), r.getToDepartmentName());
        notify(scope, r, requesterAndAttending(scope, r), "consultation-completed");
        return view(scope, r, true);
    }

    @Transactional
    public Consultation cancel(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        Referral r = lock(scope, id);
        requireAdmissionConsultation(r);
        if (!EnumSet.of(ReferralStatus.OPEN, ReferralStatus.ACCEPTED, ReferralStatus.DEFERRED).contains(r.getStatus())) {
            throw transition(r, "cancelled");
        }
        CurrentActor actor = scope.actor();
        boolean requester = actor.staffId() != null && actor.staffId().equals(r.getReferringDoctorId());
        if (!requester && !attending(scope, r) && !actor.has(InpatientAccess.OVERRIDE)) {
            throw new ScopeViolationException("CONSULTATION_CANCEL_NOT_ALLOWED", "Only the requesting or attending doctor can cancel it.");
        }
        if (blank(reason)) {
            throw new BusinessRuleException("REASON_REQUIRED", "Give a reason.");
        }
        ReferralStatus from = r.getStatus();
        if (from != ReferralStatus.OPEN) {
            careTeam.consultantDone(scope, r.getAdmissionId(), r.getId(), 0, "Consultation cancelled");
        }
        r.setStatus(ReferralStatus.CANCELLED);
        r.setClosedReason(reason.trim());
        referrals.saveAndFlush(r);
        event(scope, r, "CANCELLED", from, ReferralStatus.CANCELLED, null, null, null, reason.trim());
        if (r.getToDoctorId() != null) {
            notify(scope, r, List.of(r.getToDoctorId()), "consultation-cancelled");
        }
        return view(scope, r, true);
    }

    /** Discharge completed: open requests are closed (never left dangling) and their access ends with the admission. */
    @Transactional
    public int closeForAdmission(Scope scope, UUID admissionId, String reason) {
        int n = 0;
        for (Referral r : referrals.findByTenantIdAndHospitalIdAndAdmissionIdOrderByCreatedAtAsc(scope.tenantId(), scope.hospitalId(), admissionId)) {
            if (OPEN_STATES.contains(r.getStatus())) {
                ReferralStatus from = r.getStatus();
                r.setStatus(ReferralStatus.CLOSED);
                r.setClosedReason(reason);
                referrals.save(r);
                event(scope, r, "CLOSED", from, ReferralStatus.CLOSED, null, null, null, reason);
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ queries

    public enum Box { MINE, DEPARTMENT, SENT, ADMISSION }

    @Transactional(readOnly = true)
    public List<Consultation> list(Box box, UUID admissionId, ReferralStatus status, boolean openOnly) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        List<Object> args = new ArrayList<>(List.of(scope.tenantId(), scope.hospitalId()));
        StringBuilder where = new StringBuilder("tenant_id = ? AND hospital_id = ? AND admission_id IS NOT NULL");
        switch (box == null ? Box.MINE : box) {
            case MINE -> {
                if (actor.staffId() == null) {
                    return List.of();
                }
                where.append(" AND (to_doctor_id = ?");
                args.add(actor.staffId());
                if (actor.departmentId() != null) {
                    where.append(" OR (to_doctor_id IS NULL AND to_department_id = ?)");
                    args.add(actor.departmentId());
                }
                where.append(")");
            }
            case DEPARTMENT -> {
                if (actor.departmentId() == null) {
                    return List.of();
                }
                where.append(" AND to_department_id = ?");
                args.add(actor.departmentId());
            }
            case SENT -> {
                if (actor.staffId() == null) {
                    return List.of();
                }
                where.append(" AND referring_doctor_id = ?");
                args.add(actor.staffId());
            }
            case ADMISSION -> {
                if (admissionId == null) {
                    throw new BusinessRuleException("ADMISSION_REQUIRED", "Choose the admission.");
                }
                access.requireRead(scope, admissionId);
                where.append(" AND admission_id = ?");
                args.add(admissionId);
            }
        }
        if (status != null) {
            where.append(" AND status = ?");
            args.add(status.name());
        } else if (openOnly) {
            where.append(" AND status IN ('OPEN', 'ACCEPTED', 'IN_CONSULTATION', 'DEFERRED')");
        }
        List<UUID> ids = jdbc.queryForList("SELECT id FROM referrals WHERE " + where
                + " ORDER BY CASE priority WHEN 'STAT' THEN 0 WHEN 'URGENT' THEN 1 ELSE 2 END, created_at DESC LIMIT 200", UUID.class, args.toArray());
        List<Consultation> out = new ArrayList<>();
        for (UUID id : ids) {
            referrals.findById(id).ifPresent(r -> out.add(view(scope, r, false)));
        }
        return out;
    }

    /** Internal (discharge summary): every consultation of the admission, oldest first. */
    @Transactional(readOnly = true)
    public List<Consultation> forSummary(Scope scope, UUID admissionId) {
        return referrals.findByTenantIdAndHospitalIdAndAdmissionIdOrderByCreatedAtAsc(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().map(r -> view(scope, r, false)).toList();
    }

    @Transactional(readOnly = true)
    public Consultation get(UUID id) {
        Scope scope = scopes.hospitalScope();
        Referral r = referrals.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Consultation"));
        requireAdmissionConsultation(r);
        CurrentActor actor = scope.actor();
        boolean involved = actor.staffId() != null && (actor.staffId().equals(r.getToDoctorId()) || actor.staffId().equals(r.getReferringDoctorId())
                || (r.getToDoctorId() == null && actor.departmentId() != null && actor.departmentId().equals(r.getToDepartmentId())));
        if (!involved) {
            access.requireRead(scope, r.getAdmissionId());
        }
        return view(scope, r, true);
    }

    // ------------------------------------------------------------------ helpers

    private void chargeConsultation(Scope scope, Referral r, Encounter e, UUID serviceId) {
        var price = references.price(scope, serviceId, "GENERAL", null);
        if (!"CONSULTATION".equals(price.serviceType())) {
            throw new BusinessRuleException("CONSULTATION_SERVICE_INVALID", "Choose a consultation service from the catalogue.");
        }
        charges.post(new ChargeRequest(ChargePublisher.key("INPATIENT_CONSULTATION", r.getId()), scope.tenantId(), scope.hospitalId(),
                r.getPatientId(), r.getPatientName(), r.getPatientUhid(), e == null ? null : e.getId(), r.getAdmissionId(),
                "treatment-service", "INPATIENT_CONSULTATION", r.getId(), price.serviceId(), price.serviceCode(),
                "Specialist consultation - " + r.getToDoctorName() + " (" + r.getToDepartmentName() + ")", "CONSULTATION",
                BigDecimal.ONE, price.unitPrice(), price.taxPercent() == null ? BigDecimal.ZERO : price.taxPercent(), price.hsnSacCode(),
                price.discountAllowed(), r.getToDepartmentId(), r.getToDoctorId(), Instant.now()));
    }

    /** The encounter the request is made from: the requester's own inpatient encounter, else the admission's latest. */
    private Encounter contextEncounter(Scope scope, UUID admissionId, UUID requester) {
        List<Encounter> all = encounters.findByTenantIdAndHospitalIdAndAdmissionId(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().filter(e -> e.getStatus() != EncounterStatus.CANCELLED)
                .sorted((x, y) -> y.getStartedAt().compareTo(x.getStartedAt())).toList();
        return all.stream().filter(e -> requester.equals(e.getDoctorId()) && e.getStatus() == EncounterStatus.IN_PROGRESS).findFirst()
                .or(() -> all.stream().filter(e -> e.getStatus() == EncounterStatus.IN_PROGRESS).findFirst())
                .or(() -> all.stream().findFirst())
                .orElseThrow(() -> new BusinessRuleException("NO_INPATIENT_ENCOUNTER",
                        "Open the inpatient consultation for this admission first."));
    }

    private boolean attending(Scope scope, Referral r) {
        UUID me = scope.actor().staffId();
        if (me == null) {
            return false;
        }
        return me.equals(careTeam.access(scope, r.getAdmissionId(), me).attendingDoctorId());
    }

    private List<UUID> requesterAndAttending(Scope scope, Referral r) {
        Set<UUID> to = new LinkedHashSet<>();
        if (r.getReferringDoctorId() != null) {
            to.add(r.getReferringDoctorId());
        }
        try {
            UUID attending = careTeam.access(scope, r.getAdmissionId(), null).attendingDoctorId();
            if (attending != null) {
                to.add(attending);
            }
        } catch (RuntimeException ignored) {
            // the requester is still told
        }
        to.remove(scope.actor().staffId());
        return List.copyOf(to);
    }

    private void notify(Scope scope, Referral r, List<UUID> staff, String what) {
        if (alerts == null) {
            return;
        }
        if (staff.isEmpty() && "consultation-requested".equals(what)) {
            // No doctor named: the receiving department's doctors see it in their department list.
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", what + ":" + r.getId(), null,
                    "treatment.encounter.manage", "momsstaff://consultations", "Referral", r.getId());
            return;
        }
        if (!staff.isEmpty()) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", what + ":" + r.getId() + ":" + r.getVersion(), staff,
                    null, "momsstaff://consultations", "Referral", r.getId());
        }
    }

    private void requireReceiver(Scope scope, Referral r) {
        CurrentActor actor = scope.actor();
        if (actor.has(InpatientAccess.OVERRIDE)) {
            return;
        }
        if (actor.staffId() != null && actor.staffId().equals(r.getToDoctorId())) {
            return;
        }
        if (r.getToDoctorId() == null && actor.staffId() != null) {
            // Any doctor assigned to the receiving department may take it (checked against the staff register).
            var me = references.clinician(scope, actor.staffId(), null, DOCTORS);
            if (me.departmentIds() != null && me.departmentIds().contains(r.getToDepartmentId())) {
                return;
            }
        }
        throw new ScopeViolationException("NOT_RECEIVING_CLINICIAN", "Only the doctor or department this consultation was sent to can answer it.");
    }

    private static void requireAssignedSpecialist(Scope scope, Referral r) {
        UUID me = scope.actor().staffId();
        if (me == null || !me.equals(r.getToDoctorId())) {
            throw new ScopeViolationException("NOT_ASSIGNED_SPECIALIST", "Only the specialist the consultation is assigned to can do this.");
        }
    }

    private static void requireAdmissionConsultation(Referral r) {
        if (r.getAdmissionId() == null) {
            throw new BusinessRuleException("NOT_AN_INPATIENT_CONSULTATION", "This is an outpatient referral; use the Referrals page.");
        }
    }

    private Referral lock(Scope scope, UUID id) {
        return referrals.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Consultation"));
    }

    private static InvalidStateTransitionException transition(Referral r, String verb) {
        return new InvalidStateTransitionException("CONSULTATION_STATUS", "This consultation is "
                + r.getStatus().name().toLowerCase().replace('_', ' ') + " and cannot be " + verb + ".");
    }

    private void event(Scope scope, Referral r, String event, ReferralStatus from, ReferralStatus to, UUID fromDoctor, UUID toDoctor,
                       String toDoctorName, String note) {
        event(scope, r, event, from, to, fromDoctor, toDoctor, toDoctorName, note, null);
    }

    private void event(Scope scope, Referral r, String event, ReferralStatus from, ReferralStatus to, UUID fromDoctor, UUID toDoctor,
                       String toDoctorName, String note, String fromDoctorName) {
        CurrentActor actor = scope.actor();
        jdbc.update("""
                INSERT INTO referral_events (id, tenant_id, hospital_id, referral_id, event, from_status, to_status, from_doctor_id,
                                             from_doctor_name, to_doctor_id, to_doctor_name, note, actor_id, actor_name, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())""", UUID.randomUUID(), scope.tenantId(), scope.hospitalId(),
                r.getId(), event, from == null ? null : from.name(), to == null ? null : to.name(), fromDoctor, fromDoctorName, toDoctor,
                toDoctorName, note == null ? null : truncate(note, 1000), actor.staffId() != null ? actor.staffId() : actor.userId(),
                actor.serviceAccount() ? "System" : ActorResolver.currentDisplayName());
    }

    private Consultation view(Scope scope, Referral r, boolean withEvents) {
        Access a = null;
        try {
            a = careTeam.access(scope, r.getAdmissionId(), null);
        } catch (RuntimeException e) {
            log.debug("Admission details unavailable referralId={}", r.getId());
        }
        String problem = r.getRelatedProblemId() == null ? null
                : problems.findById(r.getRelatedProblemId()).map(p -> p.getDescription()).orElse(null);
        List<Event> events = !withEvents ? List.of() : jdbc.query("""
                SELECT event, from_status, to_status, from_doctor_name, to_doctor_name, note, actor_name, occurred_at FROM referral_events
                WHERE referral_id = ? ORDER BY occurred_at""", (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()), r.getId());
        boolean overdue = r.getTargetResponseAt() != null && r.getStatus() == ReferralStatus.OPEN && Instant.now().isAfter(r.getTargetResponseAt());
        return new Consultation(r.getId(), r.getAdmissionId(), r.getPatientId(), r.getPatientName(), r.getPatientUhid(),
                a == null ? null : a.admissionNumber(), a == null ? null : a.wardName(), a == null ? null : a.bedNumber(),
                r.getReferringDoctorId(), r.getReferringDoctorName(), r.getRequestingDepartmentId(), r.getRequestingDepartmentName(),
                r.getToDepartmentId(), r.getToDepartmentName(), r.getToDoctorId(), r.getToDoctorName(), r.getReason(), r.getClinicalContext(),
                r.getRelatedProblemId(), problem, r.getPriority(), r.getStatus(), r.getCreatedAt(), r.getTargetResponseAt(), overdue,
                r.getRespondedAt(), r.getResponseNote(), r.getDeferredReason(), r.getConsultationStartedAt(), r.getSeenEncounterId(),
                r.getConsultationFindings(), r.getConsultationAssessment(), r.getConsultationRecommendations(), r.getFollowUpInstructions(),
                r.getCompletedAt(), r.getCompletedByName(), r.getClosedReason(), events, actions(scope, r, a));
    }

    /** Buttons the signed-in user may use now (the backend checks again on every action). */
    private static List<String> actions(Scope scope, Referral r, Access a) {
        CurrentActor actor = scope.actor();
        UUID me = actor.staffId();
        List<String> out = new ArrayList<>();
        boolean assigned = me != null && me.equals(r.getToDoctorId());
        boolean deptPool = r.getToDoctorId() == null && actor.departmentId() != null && actor.departmentId().equals(r.getToDepartmentId());
        boolean requester = me != null && me.equals(r.getReferringDoctorId());
        boolean attending = me != null && a != null && me.equals(a.attendingDoctorId());
        boolean override = actor.has(InpatientAccess.OVERRIDE);
        switch (r.getStatus()) {
            case OPEN -> {
                if (assigned || deptPool || override) {
                    out.add("ACCEPT");
                    out.add("DECLINE");
                }
                if (requester || attending || actor.has(ASSIGN) || override) {
                    out.add("ASSIGN");
                    out.add("CANCEL");
                }
            }
            case ACCEPTED -> {
                if (assigned) {
                    out.add("START");
                    out.add("DEFER");
                }
                if (requester || attending || actor.has(ASSIGN) || override) {
                    out.add("ASSIGN");
                    out.add("CANCEL");
                }
            }
            case DEFERRED -> {
                if (assigned) {
                    out.add("START");
                }
                if (requester || attending || override) {
                    out.add("CANCEL");
                }
            }
            case IN_CONSULTATION -> {
                if (assigned) {
                    out.add("COMPLETE");
                }
            }
            default -> { }
        }
        return out;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

package com.tattvamedha.moms.telemedicine.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.telemedicine.config.ReferralProperties;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.*;
import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import com.tattvamedha.moms.telemedicine.entity.TeleReferral;
import com.tattvamedha.moms.telemedicine.entity.TeleReferralEvent;
import com.tattvamedha.moms.telemedicine.entity.TeleRosterEntry;
import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import com.tattvamedha.moms.telemedicine.entity.enums.ParticipantRole;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralMode;
import com.tattvamedha.moms.telemedicine.entity.enums.Specialty;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import com.tattvamedha.moms.telemedicine.repository.TeleFacilityRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleReferralEventRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleReferralRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleRosterRepository;
import com.tattvamedha.moms.telemedicine.repository.TeleSessionRepository;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spoke-to-hub teleconsultation referrals.
 *
 * <ul>
 *   <li>A spoke (AAM, PHC, CHC...) refers to a hub above it in the telemedicine network, after recording the patient's
 *       consent. The response target follows the priority.</li>
 *   <li>A hub specialist accepts (or a coordinator assigns a roster doctor), declines, or escalates to the next hub.
 *       Referrals still waiting past their target are escalated automatically ({@link ReferralEscalationJob}).</li>
 *   <li>LIVE referrals open a video room at the hub; the spoke joins it as the health worker with the patient.</li>
 *   <li>The specialist's written advice goes back to the spoke, which prescribes locally and closes the case.</li>
 * </ul>
 * A referral is visible only to the referring spoke and to the hub currently holding it.
 */
@Service
public class TeleReferralService {

    static final String HUB = "HUB";
    static final String SPOKE = "SPOKE";
    private static final String DEEP_LINK = "/telemedicine/referrals/";

    private final TeleReferralRepository referrals;
    private final TeleReferralEventRepository events;
    private final TeleFacilityRepository facilities;
    private final TeleRosterRepository roster;
    private final TeleSessionRepository sessions;
    private final TeleSessionService sessionService;
    private final ScopeResolver scopes;
    private final ReferenceDataClient references;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final NotificationPublisher notifications;
    private final ReferralProperties properties;
    private final Clock clock;
    private final ZoneId zone;

    public TeleReferralService(TeleReferralRepository referrals, TeleReferralEventRepository events,
                               TeleFacilityRepository facilities, TeleRosterRepository roster,
                               TeleSessionRepository sessions, TeleSessionService sessionService, ScopeResolver scopes,
                               ReferenceDataClient references, DocumentNumberService numbers, AuditPublisher audit,
                               NotificationPublisher notifications, ReferralProperties properties, Clock clock,
                               @Value("${moms.hospital.default-zone:Asia/Kolkata}") String zone) {
        this.referrals = referrals;
        this.events = events;
        this.facilities = facilities;
        this.roster = roster;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.scopes = scopes;
        this.references = references;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.properties = properties;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    // ------------------------------------------------------------------ where can I refer?

    /** The hubs above the caller's facility, nearest first, with their specialties and who is on duty now. */
    @Transactional(readOnly = true)
    public List<HubOption> hubs(Specialty specialty) {
        Scope scope = scopes.hospitalScope();
        List<TeleFacility> chain = hubChain(scope.tenantId(), scope.hospitalId());
        Map<UUID, List<TeleRosterEntry>> rosters = new HashMap<>();
        if (!chain.isEmpty()) {
            roster.findByTenantIdAndHospitalIdInAndActiveTrue(scope.tenantId(), chain.stream().map(TeleFacility::getHospitalId).toList())
                    .forEach(e -> rosters.computeIfAbsent(e.getHospitalId(), k -> new ArrayList<>()).add(e));
        }
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));
        List<HubOption> out = new ArrayList<>();
        for (int i = 0; i < chain.size(); i++) {
            TeleFacility f = chain.get(i);
            List<TeleRosterEntry> entries = rosters.getOrDefault(f.getHospitalId(), List.of());
            List<Specialty> offered = entries.stream().map(TeleRosterEntry::getSpecialty).distinct().sorted().toList();
            List<OnDuty> onDuty = entries.stream()
                    .filter(e -> specialty == null || e.getSpecialty() == specialty)
                    .filter(e -> e.onDutyAt(now.getDayOfWeek(), now.toLocalTime()))
                    .map(e -> new OnDuty(e.getDoctorId(), e.getDoctorName(), e.getSpecialty(), e.getEndTime()))
                    .toList();
            out.add(new HubOption(f.getHospitalId(), f.getHospitalName(), f.getFacilityLevel(), f.getDistrict(), i + 1, offered, onDuty));
        }
        return out;
    }

    /** Active hubs above a facility: its hub, that hub's hub, and so on (loops are refused when the network is saved). */
    List<TeleFacility> hubChain(UUID tenantId, UUID hospitalId) {
        TeleFacility me = facilities.findByTenantIdAndHospitalId(tenantId, hospitalId)
                .filter(TeleFacility::isActive)
                .orElseThrow(() -> new BusinessRuleException("NOT_IN_NETWORK",
                        "This facility is not in the telemedicine network yet. Ask the administrator to add it."));
        List<TeleFacility> chain = new ArrayList<>();
        Set<UUID> seen = new HashSet<>(Set.of(me.getHospitalId()));
        UUID next = me.getParentHospitalId();
        while (next != null && seen.add(next)) {
            TeleFacility hub = facilities.findByTenantIdAndHospitalId(tenantId, next).orElse(null);
            if (hub == null) {
                break;
            }
            if (hub.isActive() && hub.isHub()) {
                chain.add(hub);
            }
            next = hub.getParentHospitalId();
        }
        return chain;
    }

    // ------------------------------------------------------------------ spoke

    @Transactional
    public ReferralResponse create(CreateReferralRequest req) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleFacility spoke = facilities.findByTenantIdAndHospitalId(scope.tenantId(), scope.hospitalId()).orElse(null);
        TeleFacility hub = hubChain(scope.tenantId(), scope.hospitalId()).stream()
                .filter(f -> f.getHospitalId().equals(req.toHospitalId())).findFirst()
                .orElseThrow(() -> new BusinessRuleException("HUB_NOT_REACHABLE",
                        "Refer to one of the hubs above this facility in the telemedicine network."));
        var patient = references.activePatient(scope, req.patientId());
        Instant now = clock.instant();

        TeleReferral r = new TeleReferral();
        r.setTenantId(scope.tenantId());
        r.setReferralNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "TR"));
        r.setFromHospitalId(scope.hospitalId());
        r.setFromHospitalName(spoke.getHospitalName());
        r.setToHospitalId(hub.getHospitalId());
        r.setToHospitalName(hub.getHospitalName());
        r.setFirstToHospitalId(hub.getHospitalId());
        r.setSpecialty(req.specialty());
        r.setPriority(req.priority());
        r.setMode(req.mode());
        r.setPatientId(patient.patientId());
        r.setPatientName(patient.fullName());
        r.setPatientUhid(patient.uhid());
        r.setPatientGender(patient.gender());
        r.setPatientDateOfBirth(patient.dateOfBirth());
        r.setPatientMobile(patient.mobile());
        r.setSpokeEncounterId(req.spokeEncounterId());
        r.setChiefComplaint(req.chiefComplaint().trim());
        r.setHistory(blankToNull(req.history()));
        r.setVitals(blankToNull(req.vitals()));
        r.setProvisionalDiagnosis(blankToNull(req.provisionalDiagnosis()));
        r.setQuestion(blankToNull(req.question()));
        if (req.consentMode() == com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode.PATIENT_INITIATED) {
            throw new BusinessRuleException("CONSENT_MODE_NOT_ALLOWED", "Record verbal, written or electronic consent.");
        }
        r.setConsentMode(req.consentMode());
        r.setConsentRecordedAt(now);
        r.setServicePackage(req.servicePackage());
        if (req.pmjayStatus() != null && req.pmjayStatus() != com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.NOT_CHECKED) {
            applyPmjay(r, req.pmjayStatus(), req.pmjayBeneficiaryId(), now);
        }
        r.setReferredByUserId(actor.userId());
        r.setReferredByStaffId(actor.staffId());
        r.setReferredByName(ActorResolver.currentDisplayName());
        r.setDueAt(now.plus(properties.target(req.priority())));
        r = referrals.saveAndFlush(r);
        log(r, scope.hospitalId(), "REQUESTED", actor, hub.getHospitalName() + " · " + req.specialty() + " · " + req.priority());
        log(r, scope.hospitalId(), "CONSENT_RECORDED", actor, req.consentMode().name());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_REQUESTED", "TeleReferral",
                r.getId(), r.getPatientId(), "Teleconsultation referral " + r.getReferralNumber() + " to " + hub.getHospitalName());
        notifyHub(r);
        return view(r, SPOKE);
    }

    @Transactional
    public ReferralResponse close(UUID id, String note) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lockAs(scope, id, SPOKE);
        if (r.getStatus() != TeleReferralStatus.ADVISED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_ADVISED", "A referral is closed once the hub's advice is back.");
        }
        r.setStatus(TeleReferralStatus.CLOSED);
        r.setClosedAt(clock.instant());
        r.setClosingNote(blankToNull(note));
        log(r, scope.hospitalId(), "CLOSED", scope.actor(), r.getClosingNote());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_CLOSED", "TeleReferral",
                r.getId(), r.getPatientId(), "Teleconsultation referral closed");
        return view(r, SPOKE);
    }

    @Transactional
    public ReferralResponse cancel(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lockAs(scope, id, SPOKE);
        requireOpen(r);
        r.setStatus(TeleReferralStatus.CANCELLED);
        r.setCancelReason(reason.trim());
        r.setClosedAt(clock.instant());
        closeSession(r, "Referral cancelled");
        log(r, scope.hospitalId(), "CANCELLED", scope.actor(), r.getCancelReason());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_CANCELLED", "TeleReferral",
                r.getId(), r.getPatientId(), "Teleconsultation referral cancelled");
        return view(r, SPOKE);
    }

    // ------------------------------------------------------------------ hub

    @Transactional
    public ReferralResponse accept(UUID id, AcceptReferralRequest req) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleReferral r = lockAs(scope, id, HUB);
        if (r.getStatus() != TeleReferralStatus.REQUESTED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_WAITING",
                    r.getAssignedDoctorName() != null ? "Already accepted by " + r.getAssignedDoctorName() + "." : "This referral is no longer waiting.");
        }
        assign(scope, actor, r, req == null ? null : req.doctorId());
        log(r, scope.hospitalId(), "ACCEPTED", actor, r.getAssignedDoctorName());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_ACCEPTED", "TeleReferral",
                r.getId(), r.getPatientId(), "Teleconsultation referral accepted by " + r.getAssignedDoctorName());
        notifySpoke(r, "accepted");
        return view(r, HUB);
    }

    @Transactional
    public ReferralResponse decline(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lockAs(scope, id, HUB);
        requireOpen(r);
        r.setStatus(TeleReferralStatus.DECLINED);
        r.setDeclineReason(reason.trim());
        r.setClosedAt(clock.instant());
        closeSession(r, "Referral declined");
        log(r, scope.hospitalId(), "DECLINED", scope.actor(), r.getDeclineReason());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_DECLINED", "TeleReferral",
                r.getId(), r.getPatientId(), "Teleconsultation referral declined");
        notifySpoke(r, "declined");
        return view(r, HUB);
    }

    /** The hub has no one for this case: pass it to the next hub up the network. */
    @Transactional
    public ReferralResponse escalate(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lockAs(scope, id, HUB);
        if (r.getStatus() != TeleReferralStatus.REQUESTED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_WAITING", "Only a referral still waiting for a specialist can be escalated.");
        }
        TeleFacility next = nextHub(r).orElseThrow(() -> new BusinessRuleException("NO_HIGHER_HUB",
                r.getToHospitalName() + " has no higher hub in the telemedicine network."));
        moveTo(r, next, scope.hospitalId(), scope.actor(), reason == null ? "Escalated by the hub" : reason.trim());
        return view(r, HUB);
    }

    @Transactional
    public ReferralResponse advise(UUID id, AdviceRequest req) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleReferral r = lockAs(scope, id, HUB);
        if (r.getStatus() == TeleReferralStatus.REQUESTED && r.getMode() == ReferralMode.ASYNC) {
            assign(scope, actor, r, null);   // written advice straight away: the author takes the referral
        } else if (r.getStatus() != TeleReferralStatus.ACCEPTED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_ACCEPTED", "Accept the referral before giving advice.");
        }
        requireAssigned(actor, r);
        Instant now = clock.instant();
        r.setAssessment(blankToNull(req.assessment()));
        r.setAdvice(req.advice().trim());
        r.setSuggestedMedicines(blankToNull(req.suggestedMedicines()));
        r.setInvestigations(blankToNull(req.investigations()));
        r.setFollowUp(blankToNull(req.followUp()));
        r.setTransferRecommended(Boolean.TRUE.equals(req.transferRecommended()));
        r.setAdvisedAt(now);
        r.setStatus(TeleReferralStatus.ADVISED);
        closeSession(r, "Advice given");
        log(r, scope.hospitalId(), "ADVISED", actor, r.isTransferRecommended() ? "Transfer to the hub recommended" : null);
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_ADVISED", "TeleReferral",
                r.getId(), r.getPatientId(), "Specialist advice given on teleconsultation referral");
        notifySpoke(r, "advised");
        return view(r, HUB);
    }

    // ------------------------------------------------------------------ both sides

    @Transactional(readOnly = true)
    public PageResponse<ReferralResponse> list(String box, TeleReferralStatus status, boolean overdue, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size)));
        Instant now = clock.instant();
        if ("OUTGOING".equalsIgnoreCase(box)) {
            return PageResponse.of(referrals.outgoing(scope.tenantId(), scope.hospitalId(), status,
                    pageable.withSort(Sort.by(Sort.Direction.DESC, "createdAt"))), r -> ReferralResponse.of(r, now, SPOKE));
        }
        return PageResponse.of(referrals.incoming(scope.tenantId(), scope.hospitalId(), status, overdue, now,
                pageable.withSort(Sort.by("dueAt"))), r -> ReferralResponse.of(r, now, HUB));
    }

    @Transactional(readOnly = true)
    public ReferralResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = referrals.findById(id).filter(x -> x.getTenantId().equals(scope.tenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Referral"));
        return view(r, side(scope, r));
    }

    @Transactional(readOnly = true)
    public List<ReferralEventResponse> events(UUID id) {
        get(id);
        return events.findByReferralIdOrderByOccurredAtAsc(id).stream().map(ReferralEventResponse::of).toList();
    }

    /** LIVE referrals: the hub doctor (moderator) or the spoke health worker with the patient enters the room. */
    @Transactional
    public JoinTicket join(UUID id, Boolean audioOnly) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = referrals.findById(id).filter(x -> x.getTenantId().equals(scope.tenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Referral"));
        String side = side(scope, r);
        if (r.getMode() != ReferralMode.LIVE || r.getStatus() != TeleReferralStatus.ACCEPTED || r.getSessionId() == null) {
            throw new InvalidStateTransitionException("REFERRAL_ROOM_NOT_OPEN",
                    "The video room opens when the hub specialist accepts a live referral.");
        }
        TeleSession s = sessions.findById(r.getSessionId()).orElseThrow(() -> new ResourceNotFoundException("Teleconsultation"));
        if (HUB.equals(side)) {
            requireAssigned(scope.actor(), r);
            return sessionService.admit(s, ParticipantRole.DOCTOR, scope.actor(), audioOnly);
        }
        return sessionService.admit(s, ParticipantRole.ASSISTANT, scope.actor(), audioOnly);
    }

    // ------------------------------------------------------------------ store-and-forward: questions to the spoke

    /** The hub specialist needs more before advising (another view, a repeat ECG, a lab value). */
    @Transactional
    public ReferralResponse requestInfo(UUID id, String question) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        TeleReferral r = lockAs(scope, id, HUB);
        if (r.getStatus() == TeleReferralStatus.REQUESTED && r.getMode() == ReferralMode.ASYNC) {
            assign(scope, actor, r, null);   // asking a question takes the written referral, like advising does
        } else if (r.getStatus() != TeleReferralStatus.ACCEPTED) {
            throw new InvalidStateTransitionException("REFERRAL_NOT_ACCEPTED", "Accept the referral before asking for more information.");
        }
        requireAssigned(actor, r);
        r.setInfoRequest(question.trim());
        r.setInfoRequestedAt(clock.instant());
        r.setInfoProvidedAt(null);
        log(r, scope.hospitalId(), "INFO_REQUESTED", actor, r.getInfoRequest());
        notifySpoke(r, "info-requested-" + r.getInfoRequestedAt().toEpochMilli());
        return view(r, HUB);
    }

    /** The referring facility answers the hub's question (after adding any files asked for). */
    @Transactional
    public ReferralResponse replyInfo(UUID id, String reply) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = lockAs(scope, id, SPOKE);
        requireOpen(r);
        if (r.getInfoRequestedAt() == null || r.getInfoProvidedAt() != null) {
            throw new InvalidStateTransitionException("NO_OPEN_QUESTION", "The hub has not asked for more information.");
        }
        r.setInfoProvidedAt(clock.instant());
        log(r, scope.hospitalId(), "INFO_PROVIDED", scope.actor(), reply.trim());
        if (r.getAssignedDoctorId() != null) {
            notifications.toStaff(r.getTenantId(), r.getToHospitalId(), "STAFF_WORKLIST_ITEM", "tele-referral-info:" + r.getId() + ":"
                            + r.getInfoProvidedAt().toEpochMilli(), List.of(r.getAssignedDoctorId()), null, DEEP_LINK + r.getId(),
                    Map.of("referralNumber", r.getReferralNumber()), "TeleReferral", r.getId());
        }
        return view(r, SPOKE);
    }

    // ------------------------------------------------------------------ Ayushman Bharat (PM-JAY)

    /**
     * Records the patient's PM-JAY cover as checked by staff on either side (the spoke at referral, or the hub's Arogya
     * Mitra before a transfer). Allowed until the referral is closed, cancelled or declined.
     */
    @Transactional
    public ReferralResponse recordPmjay(UUID id, PmjayRequest req) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = referrals.lock(id, scope.tenantId()).orElseThrow(() -> new ResourceNotFoundException("Referral"));
        String side = side(scope, r);
        if (r.getStatus() == TeleReferralStatus.CLOSED || r.getStatus() == TeleReferralStatus.CANCELLED
                || r.getStatus() == TeleReferralStatus.DECLINED) {
            throw new InvalidStateTransitionException("REFERRAL_CLOSED", "This referral is " + r.getStatus().name().toLowerCase() + ".");
        }
        applyPmjay(r, req.status(), req.beneficiaryId(), clock.instant());
        log(r, scope.hospitalId(), "PMJAY_STATUS_RECORDED", scope.actor(), req.status().name());
        audit.record(r.getTenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "TELE_REFERRAL_PMJAY_RECORDED", "TeleReferral",
                r.getId(), r.getPatientId(), "PM-JAY status recorded: " + req.status().name());
        return view(r, side);
    }

    /** Where the patient could be transferred: the hubs above the referring facility, nearest first, with PM-JAY empanelment. */
    @Transactional(readOnly = true)
    public List<TransferOption> transferOptions(UUID id) {
        Scope scope = scopes.hospitalScope();
        TeleReferral r = referrals.findById(id).filter(x -> x.getTenantId().equals(scope.tenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Referral"));
        side(scope, r);
        List<TeleFacility> chain = hubChain(scope.tenantId(), r.getFromHospitalId());
        List<TransferOption> out = new ArrayList<>();
        for (int i = 0; i < chain.size(); i++) {
            TeleFacility f = chain.get(i);
            out.add(new TransferOption(f.getHospitalId(), f.getHospitalName(), f.getFacilityLevel(), f.getDistrict(), i + 1,
                    f.isPmjayEmpanelled(), f.getHospitalId().equals(r.getToHospitalId())));
        }
        return out;
    }

    private void applyPmjay(TeleReferral r, com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus status, String beneficiaryId, Instant now) {
        String id = blankToNull(beneficiaryId);
        if (status == com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.BENEFICIARY && id == null) {
            throw new BusinessRuleException("PMJAY_ID_REQUIRED", "Enter the PM-JAY ID from the Ayushman card or the beneficiary portal.");
        }
        r.setPmjayStatus(status);
        r.setPmjayBeneficiaryId(status == com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.BENEFICIARY ? id.toUpperCase() : null);
        r.setPmjayCheckedAt(status == com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.NOT_CHECKED ? null : now);
        r.setPmjayCheckedByName(status == com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus.NOT_CHECKED ? null : ActorResolver.currentDisplayName());
    }

    // ------------------------------------------------------------------ escalation job

    /** One overdue referral: escalated to the next hub, or (at the top / after the limit) flagged once. */
    @Transactional
    public void handleOverdue(UUID id) {
        TeleReferral r = referrals.findById(id).orElse(null);
        if (r == null) {
            return;
        }
        r = referrals.lock(id, r.getTenantId()).orElse(null);
        Instant now = clock.instant();
        if (r == null || r.getStatus() != TeleReferralStatus.REQUESTED || !r.getDueAt().isBefore(now) || r.isOverdueNotified()) {
            return;
        }
        Optional<TeleFacility> next = Boolean.TRUE.equals(properties.autoEscalate()) && r.getEscalationCount() < properties.maxEscalations()
                ? nextHub(r) : Optional.empty();
        if (next.isPresent()) {
            moveTo(r, next.get(), null, null, "No specialist accepted within the response target");
        } else {
            r.setOverdueNotified(true);
            log(r, null, "OVERDUE", null, "Response target passed at " + r.getToHospitalName());
            notifications.toStaff(r.getTenantId(), r.getToHospitalId(), "STAFF_WORKLIST_ITEM", "tele-referral-overdue:" + r.getId(),
                    null, "appointment.consult", DEEP_LINK + r.getId(), Map.of("referralNumber", r.getReferralNumber()),
                    "TeleReferral", r.getId());
        }
    }

    // ------------------------------------------------------------------ internals

    private void moveTo(TeleReferral r, TeleFacility next, UUID actingHospital, CurrentActor actor, String note) {
        UUID from = r.getToHospitalId();
        String fromName = r.getToHospitalName();
        r.setToHospitalId(next.getHospitalId());
        r.setToHospitalName(next.getHospitalName());
        r.setEscalationCount(r.getEscalationCount() + 1);
        Instant now = clock.instant();
        r.setEscalatedAt(now);
        r.setDueAt(now.plus(properties.target(r.getPriority())));
        r.setOverdueNotified(false);
        log(r, actingHospital, "ESCALATED", actor, fromName + " → " + next.getHospitalName() + (note == null ? "" : ": " + note));
        audit.record(r.getTenantId(), from, AuditCategory.CLINICAL_ACTION, "TELE_REFERRAL_ESCALATED", "TeleReferral", r.getId(),
                r.getPatientId(), "Teleconsultation referral escalated from " + fromName + " to " + next.getHospitalName());
        notifyHub(r);
        notifySpoke(r, "escalated");
    }

    private Optional<TeleFacility> nextHub(TeleReferral r) {
        return facilities.findByTenantIdAndHospitalId(r.getTenantId(), r.getToHospitalId())
                .map(TeleFacility::getParentHospitalId)
                .flatMap(p -> {
                    // walk up past inactive / non-hub entries
                    Set<UUID> seen = new HashSet<>();
                    UUID cursor = p;
                    while (cursor != null && seen.add(cursor)) {
                        TeleFacility f = facilities.findByTenantIdAndHospitalId(r.getTenantId(), cursor).orElse(null);
                        if (f == null) {
                            return Optional.<TeleFacility>empty();
                        }
                        if (f.isActive() && f.isHub() && !f.getHospitalId().equals(r.getFromHospitalId())) {
                            return Optional.of(f);
                        }
                        cursor = f.getParentHospitalId();
                    }
                    return Optional.<TeleFacility>empty();
                });
    }

    void assign(Scope scope, CurrentActor actor, TeleReferral r, UUID doctorId) {
        UUID doctor = doctorId == null ? actor.staffId() : doctorId;
        if (doctor == null) {
            throw new BusinessRuleException("NOT_A_CLINICIAN", "Your account is not linked to a doctor's staff record.");
        }
        if (!doctor.equals(actor.staffId()) && !actor.has("appointment.manage")) {
            throw new ScopeViolationException("ASSIGN_NOT_ALLOWED", "Only a coordinator can assign the referral to another doctor.");
        }
        String name = references.clinician(scope, doctor, null, null).displayName();
        Instant now = clock.instant();
        r.setAssignedDoctorId(doctor);
        r.setAssignedDoctorName(name);
        r.setAcceptedAt(now);
        r.setStatus(TeleReferralStatus.ACCEPTED);
        if (r.getMode() == ReferralMode.LIVE && r.getSessionId() == null) {
            TeleSession s = sessionService.openForReferral(r.getTenantId(), r.getToHospitalId(), r.getId(), r.getReferralNumber(),
                    r.getPatientId(), r.getPatientName(), r.getPatientUhid(), doctor, name, r.getConsentMode(), r.getConsentRecordedAt());
            s.setServicePackage(r.getServicePackage());
            r.setSessionId(s.getId());
        }
        if (doctorId != null && !doctorId.equals(actor.staffId())) {
            notifications.toStaff(r.getTenantId(), r.getToHospitalId(), "STAFF_TASK_ASSIGNED", "tele-referral-assigned:" + r.getId() + ":" + doctor,
                    List.of(doctor), null, DEEP_LINK + r.getId(), Map.of("referralNumber", r.getReferralNumber()), "TeleReferral", r.getId());
        }
    }

    static void requireAssigned(CurrentActor actor, TeleReferral r) {
        if (actor.staffId() != null && actor.staffId().equals(r.getAssignedDoctorId())) {
            return;
        }
        if (actor.has("appointment.manage")) {
            return;
        }
        throw new ScopeViolationException("NOT_ASSIGNED_SPECIALIST", "Only the specialist who accepted this referral can do this.");
    }

    static void requireOpen(TeleReferral r) {
        if (!r.getStatus().open()) {
            throw new InvalidStateTransitionException("REFERRAL_CLOSED", "This referral is " + r.getStatus().name().toLowerCase() + ".");
        }
    }

    private void closeSession(TeleReferral r, String note) {
        if (r.getSessionId() != null) {
            sessions.findById(r.getSessionId()).ifPresent(s -> sessionService.closeQuietly(s, note));
        }
    }

    /** Loads with a row lock and checks the caller acts from the expected side (spoke or current hub). */
    TeleReferral lockAs(Scope scope, UUID id, String expected) {
        TeleReferral r = referrals.lock(id, scope.tenantId()).orElseThrow(() -> new ResourceNotFoundException("Referral"));
        String side = side(scope, r);
        if (!expected.equals(side)) {
            throw new ScopeViolationException("WRONG_SIDE", HUB.equals(expected)
                    ? "Only the hub holding this referral can do this." : "Only the referring facility can do this.");
        }
        return r;
    }

    /** HUB or SPOKE for the caller's hospital; any other hospital does not see the referral at all. */
    static String side(Scope scope, TeleReferral r) {
        if (r.getToHospitalId().equals(scope.hospitalId())) {
            return HUB;
        }
        if (r.getFromHospitalId().equals(scope.hospitalId())) {
            return SPOKE;
        }
        throw new ResourceNotFoundException("Referral");
    }

    ReferralResponse view(TeleReferral r, String side) {
        return ReferralResponse.of(r, clock.instant(), side);
    }

    void log(TeleReferral r, UUID hospitalId, String type, CurrentActor actor, String note) {
        TeleReferralEvent e = new TeleReferralEvent();
        e.setReferralId(r.getId());
        e.setHospitalId(hospitalId);
        e.setEventType(type);
        e.setActorUserId(actor == null ? null : actor.userId());
        e.setActorName(actor == null ? "system" : truncate(ActorResolver.currentDisplayName(), 200));
        e.setNote(truncate(note, 500));
        e.setOccurredAt(clock.instant());
        events.save(e);
    }

    /** New work at the hub: the specialists on duty for the specialty, or every doctor there when nobody is rostered. */
    void notifyHub(TeleReferral r) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));
        List<UUID> onDuty = roster.findByTenantIdAndHospitalIdInAndActiveTrue(r.getTenantId(), List.of(r.getToHospitalId())).stream()
                .filter(e -> e.getSpecialty() == r.getSpecialty() && e.onDutyAt(now.getDayOfWeek(), now.toLocalTime()))
                .map(TeleRosterEntry::getDoctorId).distinct().toList();
        notifications.toStaff(r.getTenantId(), r.getToHospitalId(), "STAFF_WORKLIST_ITEM",
                "tele-referral:" + r.getId() + ":" + r.getToHospitalId() + ":" + r.getEscalationCount(),
                onDuty.isEmpty() ? null : onDuty, onDuty.isEmpty() ? "appointment.consult" : null, DEEP_LINK + r.getId(),
                Map.of("referralNumber", r.getReferralNumber(), "priority", r.getPriority().name()), "TeleReferral", r.getId());
    }

    void notifySpoke(TeleReferral r, String what) {
        if (r.getReferredByStaffId() == null) {
            return;
        }
        notifications.toStaff(r.getTenantId(), r.getFromHospitalId(), "STAFF_TASK_ASSIGNED",
                "tele-referral-" + what + ":" + r.getId() + ":" + r.getEscalationCount(), List.of(r.getReferredByStaffId()), null,
                DEEP_LINK + r.getId(), Map.of("referralNumber", r.getReferralNumber()), "TeleReferral", r.getId());
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}

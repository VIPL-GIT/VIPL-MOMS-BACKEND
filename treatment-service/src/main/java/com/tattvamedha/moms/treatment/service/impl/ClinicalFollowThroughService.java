package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.AdministrationView;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.ChartItem;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.CompleteReferralRequest;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.MedicationChart;
import com.tattvamedha.moms.treatment.dto.FollowThroughDtos.RecordAdministrationRequest;
import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.MedicationAdministration;
import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.Referral;
import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;
import com.tattvamedha.moms.treatment.mapper.PrescriptionItemMapper;
import com.tattvamedha.moms.treatment.mapper.ReferralMapper;
import com.tattvamedha.moms.treatment.repository.EncounterRepository;
import com.tattvamedha.moms.treatment.repository.MedicationAdministrationRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionItemRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionRepository;
import com.tattvamedha.moms.treatment.repository.ReferralRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What happens after the consultation: referrals are answered, single medicines are stopped, and inpatient doses are
 * charted against the prescription they belong to.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicalFollowThroughService {

    /** A second "given" for the same medicine inside this window needs an explicit confirmation. */
    static final Duration REPEAT_DOSE_WINDOW = Duration.ofMinutes(30);
    private static final Duration MAX_BACKDATE = Duration.ofHours(24);
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    private final ScopeResolver scopes;
    private final ReferralRepository referrals;
    private final EncounterRepository encounters;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionItemRepository items;
    private final MedicationAdministrationRepository administrations;
    private final ReferralMapper referralMapper;
    private final PrescriptionItemMapper itemMapper;
    private final AuditPublisher audit;
    private final OutboxService outbox;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NotificationPublisher alerts;

    /** Phase 21: scheduled doses and ward coverage (optional so unit tests can build this class without them). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NursingCareService nursingCare;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.client.NursingAccessClient nursingAccess;

    // ================================================================== referrals

    public enum Box { MINE, SENT, ALL }

    @Transactional(readOnly = true)
    public PageResponse<ReferralResponse> inbox(Box box, ReferralStatus status, int page, int size) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        Specification<Referral> who = switch (box == null ? Box.MINE : box) {
            case MINE -> (root, q, cb) -> {
                List<Predicate> any = new ArrayList<>();
                if (actor.staffId() != null) any.add(cb.equal(root.get("toDoctorId"), actor.staffId()));
                if (actor.departmentId() != null) {
                    any.add(cb.and(cb.isNull(root.get("toDoctorId")), cb.equal(root.get("toDepartmentId"), actor.departmentId())));
                }
                return any.isEmpty() ? cb.disjunction() : cb.or(any.toArray(Predicate[]::new));
            };
            case SENT -> actor.staffId() == null ? (root, q, cb) -> cb.disjunction() : Specs.eq("referringDoctorId", actor.staffId());
            case ALL -> null;
        };
        Specification<Referral> spec = Specs.<Referral>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status), who);
        return PageResponse.of(referrals.findAll(spec, PageRequests.bounded(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
                referralMapper::toResponse);
    }

    @Transactional
    public ReferralResponse accept(UUID referralId, String note) {
        Scope scope = scopes.hospitalScope();
        Referral r = referral(scope, referralId);
        requireInternal(r);
        requireStatus(r, ReferralStatus.OPEN, "accepted");
        assertReceivingClinician(scope.actor(), r);
        if (r.getToDoctorId() == null) {
            r.setToDoctorId(scope.actor().staffId());
            r.setToDoctorName(ActorResolver.currentDisplayName());
        }
        respond(scope, r, ReferralStatus.ACCEPTED, note);
        return referralMapper.toResponse(r);
    }

    @Transactional
    public ReferralResponse decline(UUID referralId, String reason) {
        Scope scope = scopes.hospitalScope();
        Referral r = referral(scope, referralId);
        requireInternal(r);
        requireStatus(r, ReferralStatus.OPEN, "declined");
        assertReceivingClinician(scope.actor(), r);
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the referral is declined so the referring doctor can act on it.");
        }
        respond(scope, r, ReferralStatus.DECLINED, reason);
        if (alerts != null && r.getReferringDoctorId() != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_TASK_ASSIGNED", "referral-declined:" + r.getId(),
                    List.of(r.getReferringDoctorId()), null, "momsstaff://opd", "Referral", r.getId());
        }
        return referralMapper.toResponse(r);
    }

    @Transactional
    public ReferralResponse complete(UUID referralId, CompleteReferralRequest request) {
        Scope scope = scopes.hospitalScope();
        Referral r = referral(scope, referralId);
        CurrentActor actor = scope.actor();
        if (r.getReferralType() == ReferralType.EXTERNAL) {
            // An outside referral is closed by the referring side once the patient has been sent.
            requireStatus(r, ReferralStatus.OPEN, "completed");
            boolean referrer = actor.staffId() != null && actor.staffId().equals(r.getReferringDoctorId());
            if (!referrer && !actor.has("treatment.encounter.override")) {
                throw new ScopeViolationException("NOT_REFERRING_CLINICIAN", "Only the referring doctor can close an outside referral.");
            }
        } else {
            requireStatus(r, ReferralStatus.ACCEPTED, "completed");
            assertReceivingClinician(actor, r);
        }
        UUID seen = request == null ? null : request.seenEncounterId();
        if (seen != null) {
            Encounter e = encounters.findByIdAndTenantIdAndHospitalId(seen, scope.tenantId(), scope.hospitalId())
                    .orElseThrow(() -> new ResourceNotFoundException("Encounter"));
            if (!e.getPatientId().equals(r.getPatientId())) {
                throw new BusinessRuleException("REFERRAL_PATIENT_MISMATCH", "That consultation is for a different patient.");
            }
            r.setSeenEncounterId(seen);
        }
        r.setStatus(ReferralStatus.COMPLETED);
        r.setCompletedAt(Instant.now());
        if (request != null && request.note() != null && !request.note().isBlank()) r.setResponseNote(request.note());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "REFERRAL_COMPLETED", "Referral",
                r.getId(), r.getPatientId(), seen == null ? null : "seen in encounter " + seen);
        return referralMapper.toResponse(r);
    }

    private void respond(Scope scope, Referral r, ReferralStatus to, String note) {
        r.setStatus(to);
        r.setRespondedAt(Instant.now());
        r.setRespondedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        r.setResponseNote(note == null || note.isBlank() ? null : note.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "REFERRAL_" + to.name(), "Referral",
                r.getId(), r.getPatientId(), null);
    }

    private Referral referral(Scope scope, UUID id) {
        return referrals.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Referral"));
    }

    private static void requireInternal(Referral r) {
        if (r.getReferralType() != ReferralType.INTERNAL) {
            throw new BusinessRuleException("REFERRAL_EXTERNAL", "An outside referral is not accepted here; the referring doctor closes it once the patient is sent.");
        }
    }

    private static void requireStatus(Referral r, ReferralStatus expected, String verb) {
        if (r.getStatus() != expected) {
            throw new InvalidStateTransitionException("REFERRAL_STATUS",
                    "This referral is " + r.getStatus().name().toLowerCase() + " and cannot be " + verb + ".");
        }
    }

    /** The doctor it was sent to, a clinician of the receiving department (when no doctor was named), or an override holder. */
    private static void assertReceivingClinician(CurrentActor actor, Referral r) {
        if (actor.has("treatment.encounter.override")) return;
        if (actor.staffId() != null && actor.staffId().equals(r.getToDoctorId())) return;
        if (r.getToDoctorId() == null && actor.departmentId() != null && actor.departmentId().equals(r.getToDepartmentId())) return;
        throw new ScopeViolationException("NOT_RECEIVING_CLINICIAN", "Only the doctor or department this referral was sent to can answer it.");
    }

    // ================================================================== stopping one medicine

    @Transactional
    public PrescriptionItemResponse discontinue(UUID prescriptionId, UUID itemId, String reason) {
        Scope scope = scopes.hospitalScope();
        Prescription p = prescriptions.findByIdAndTenantIdAndHospitalId(prescriptionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        PrescriptionItem item = items.findByIdAndTenantIdAndHospitalId(itemId, scope.tenantId(), scope.hospitalId())
                .filter(i -> i.getPrescription().getId().equals(p.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Prescription item"));
        CurrentActor actor = scope.actor();
        boolean prescriber = actor.staffId() != null
                && (actor.staffId().equals(p.getPrescriberId()) || actor.staffId().equals(p.getEncounter().getDoctorId()));
        if (!prescriber && !actor.has("treatment.encounter.override")) {
            throw new ScopeViolationException("NOT_TREATING_CLINICIAN", "Only the prescribing or treating doctor can stop this medicine.");
        }
        if (p.getStatus() == PrescriptionStatus.CANCELLED) {
            throw new InvalidStateTransitionException("PRESCRIPTION_CANCELLED", "This prescription was cancelled; nothing on it is active.");
        }
        if (item.getDiscontinuedAt() != null) {
            throw new InvalidStateTransitionException("ALREADY_DISCONTINUED", item.getMedicineName() + " has already been stopped.");
        }
        item.setDiscontinuedAt(Instant.now());
        item.setDiscontinuedBy(actor.staffId() != null ? actor.staffId() : actor.userId());
        item.setDiscontinueReason(reason.trim());
        outbox.enqueue(new OutboxMessage("PRESCRIPTION_ITEM_DISCONTINUED", "PrescriptionItem", item.getId(), "pharmacy-service",
                "/api/v1/pharmacy/internal/prescriptions/items/discontinue", scope.tenantId(), scope.hospitalId(),
                "rx-item-stop:" + item.getId(), Map.of("prescriptionId", p.getId(), "prescriptionItemId", item.getId(), "reason", reason.trim())));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "PRESCRIPTION_ITEM_DISCONTINUED",
                "PrescriptionItem", item.getId(), p.getPatientId(), item.getMedicineName());
        PrescriptionItemResponse response = itemMapper.toResponse(item);
        if (nursingCare != null) {
            nursingCare.onDiscontinued(item.getId(), reason.trim()); // doses not yet charted are no longer due
        }
        return response;
    }

    /** Puts one medicine on hold (no new doses become due) or resumes it. Prescriber or treating doctor only. */
    @Transactional
    public PrescriptionItemResponse hold(UUID prescriptionId, UUID itemId, String reason, boolean resume) {
        Scope scope = scopes.hospitalScope();
        Prescription p = prescriptions.findByIdAndTenantIdAndHospitalId(prescriptionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        PrescriptionItem item = items.findByIdAndTenantIdAndHospitalId(itemId, scope.tenantId(), scope.hospitalId())
                .filter(i -> i.getPrescription().getId().equals(p.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Prescription item"));
        CurrentActor actor = scope.actor();
        boolean prescriber = actor.staffId() != null
                && (actor.staffId().equals(p.getPrescriberId()) || actor.staffId().equals(p.getEncounter().getDoctorId()));
        if (!prescriber && !actor.has("treatment.encounter.override")) {
            throw new ScopeViolationException("NOT_TREATING_CLINICIAN", "Only the prescribing or treating doctor can hold or resume this medicine.");
        }
        if (p.getStatus() == PrescriptionStatus.CANCELLED || item.getDiscontinuedAt() != null) {
            throw new InvalidStateTransitionException("ORDER_NOT_ACTIVE", item.getMedicineName() + " is no longer active.");
        }
        if (resume) {
            if (item.getHeldAt() == null) {
                throw new InvalidStateTransitionException("NOT_ON_HOLD", item.getMedicineName() + " is not on hold.");
            }
            item.setHeldAt(null);
            item.setHeldBy(null);
            item.setHoldReason(null);
        } else {
            if (reason == null || reason.isBlank()) {
                throw new BusinessRuleException("REASON_REQUIRED", "Say why the medicine is on hold.");
            }
            if (item.getHeldAt() != null) {
                throw new InvalidStateTransitionException("ALREADY_ON_HOLD", item.getMedicineName() + " is already on hold.");
            }
            item.setHeldAt(Instant.now());
            item.setHeldBy(actor.staffId() != null ? actor.staffId() : actor.userId());
            item.setHoldReason(reason.trim());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, resume ? "PRESCRIPTION_ITEM_RESUMED" : "PRESCRIPTION_ITEM_HELD",
                "PrescriptionItem", item.getId(), p.getPatientId(), resume ? item.getMedicineName() : item.getMedicineName() + ": " + reason.trim());
        PrescriptionItemResponse response = itemMapper.toResponse(item);
        if (nursingCare != null) {
            if (resume) {
                nursingCare.onResumed(item.getId());
            } else {
                nursingCare.onHeld(item.getId(), reason.trim());
            }
        }
        return response;
    }

    // ================================================================== medication chart (MAR)

    /** Every medicine prescribed during the admission (and, optionally, at the admitting consultation), with its doses. */
    @Transactional(readOnly = true)
    public MedicationChart chart(UUID admissionId, UUID admittingEncounterId) {
        Scope scope = scopes.hospitalScope();
        Map<UUID, Encounter> byId = new LinkedHashMap<>();
        encounters.findByTenantIdAndHospitalIdAndAdmissionId(scope.tenantId(), scope.hospitalId(), admissionId)
                .forEach(e -> byId.put(e.getId(), e));
        if (admittingEncounterId != null) {
            encounters.findByIdAndTenantIdAndHospitalId(admittingEncounterId, scope.tenantId(), scope.hospitalId())
                    .ifPresent(e -> byId.put(e.getId(), e));
        }
        UUID patientId = byId.values().stream().map(Encounter::getPatientId).findFirst().orElse(null);
        if (byId.values().stream().anyMatch(e -> !e.getPatientId().equals(patientId))) {
            throw new BusinessRuleException("ADMISSION_PATIENT_MISMATCH", "The admitting consultation belongs to a different patient.");
        }
        List<Prescription> rx = byId.keySet().stream()
                .flatMap(id -> prescriptions.findByEncounter_IdOrderByIssuedAtAsc(id).stream())
                .filter(p -> p.getStatus() != PrescriptionStatus.CANCELLED)
                .toList();
        Map<UUID, Prescription> rxById = rx.stream().collect(Collectors.toMap(Prescription::getId, p -> p));
        List<PrescriptionItem> all = rx.stream().flatMap(p -> items.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream()).toList();
        Map<UUID, List<MedicationAdministration>> doses = all.isEmpty() ? Map.of()
                : administrations.findByItem_IdInOrderByAdministeredAtDesc(all.stream().map(PrescriptionItem::getId).toList()).stream()
                .collect(Collectors.groupingBy(a -> a.getItem().getId()));
        List<ChartItem> chart = all.stream().map(i -> {
            Prescription p = rxById.get(i.getPrescription().getId());
            List<MedicationAdministration> given = doses.getOrDefault(i.getId(), List.of());
            Instant last = given.stream().filter(a -> a.getOutcome() == AdministrationOutcome.GIVEN && a.getEnteredInErrorAt() == null)
                    .map(MedicationAdministration::getAdministeredAt).max(Comparator.naturalOrder()).orElse(null);
            return new ChartItem(i.getId(), p.getId(), p.getPrescriptionNumber(), p.getEncounter().getId(), p.getPrescriberName(),
                    p.getIssuedAt(), i.getMedicineName(), i.getStrength(), i.getDosageForm(), i.getDose(),
                    i.getRoute() == null ? null : i.getRoute().name(), i.getFrequency(), i.getDurationDays(), i.getInstructions(),
                    i.getDiscontinuedAt() == null, i.getDiscontinuedAt(), i.getDiscontinueReason(), last,
                    given.stream().limit(20).map(ClinicalFollowThroughService::view).toList(),
                    i.getAdministrationTimes(), i.getStartAt(), i.getStopAt(), i.isPrn(), i.getPrnInstructions(), i.isInfusion(),
                    i.getInfusionRate(), i.getInfusionVolume(), i.getHeldAt(), i.getHoldReason());
        }).sorted(Comparator.comparing(ChartItem::active).reversed().thenComparing(ChartItem::medicineName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new MedicationChart(admissionId, patientId, chart);
    }

    @Transactional
    public AdministrationView record(UUID itemId, RecordAdministrationRequest r) {
        Scope scope = scopes.hospitalScope();
        PrescriptionItem item = items.findByIdAndTenantIdAndHospitalId(itemId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription item"));
        Prescription p = item.getPrescription();
        if (p.getStatus() == PrescriptionStatus.CANCELLED) {
            throw new InvalidStateTransitionException("PRESCRIPTION_CANCELLED", "This prescription was cancelled; its medicines cannot be charted.");
        }
        if (item.getDiscontinuedAt() != null) {
            throw new InvalidStateTransitionException("MEDICINE_DISCONTINUED", item.getMedicineName() + " was stopped by the doctor and cannot be charted.");
        }
        if (item.getHeldAt() != null) {
            throw new InvalidStateTransitionException("ORDER_ON_HOLD", item.getMedicineName() + " is on hold: " + item.getHoldReason());
        }
        if (item.getAdministrationTimes() != null && !item.getAdministrationTimes().isBlank() && !item.isPrn() && !item.isInfusion()) {
            throw new BusinessRuleException("USE_SCHEDULED_DOSE", item.getMedicineName()
                    + " has scheduled doses. Record it from the ward worklist so each dose is charted once.");
        }
        if (item.isInfusion()) {
            throw new BusinessRuleException("USE_INFUSION_RECORD", item.getMedicineName() + " is an infusion. Start and monitor it from the ward worklist.");
        }
        if (r.outcome() != AdministrationOutcome.GIVEN && (r.reason() == null || r.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the dose was " + r.outcome().name().toLowerCase() + ".");
        }
        UUID chartAdmission = r.admissionId() != null ? r.admissionId() : p.getEncounter().getAdmissionId();
        if (nursingAccess != null && chartAdmission != null) {
            var decision = nursingAccess.access(scope, chartAdmission);
            if (!decision.patientId().equals(p.getPatientId())) {
                throw new BusinessRuleException("ADMISSION_PATIENT_MISMATCH", "This admission belongs to a different patient.");
            }
            if (!decision.active()) {
                throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This patient is no longer admitted; nothing more can be charted.");
            }
            if (!decision.covered()) {
                throw new ScopeViolationException("NOT_ON_WARD_COVERAGE", "You are not on duty for "
                        + (decision.wardName() == null ? "this patient's ward" : decision.wardName()) + ".");
            }
        }
        Instant now = Instant.now();
        Instant at = r.administeredAt() == null ? now : r.administeredAt();
        if (at.isAfter(now.plus(CLOCK_SKEW)) || at.isBefore(now.minus(MAX_BACKDATE))) {
            throw new BusinessRuleException("ADMINISTRATION_TIME_INVALID", "The time must be within the last 24 hours and not in the future.");
        }
        if (r.outcome() == AdministrationOutcome.GIVEN && !Boolean.TRUE.equals(r.confirmRepeatDose())) {
            administrations.findByItem_IdInOrderByAdministeredAtDesc(List.of(item.getId())).stream()
                    .filter(a -> a.getOutcome() == AdministrationOutcome.GIVEN && a.getEnteredInErrorAt() == null)
                    .filter(a -> Duration.between(a.getAdministeredAt(), at).abs().compareTo(REPEAT_DOSE_WINDOW) < 0)
                    .findFirst()
                    .ifPresent(a -> {
                        throw new BusinessRuleException("DOSE_RECENTLY_GIVEN", item.getMedicineName() + " was already given at "
                                + CLOCK.format(a.getAdministeredAt()) + (a.getAdministeredByName() == null ? "" : " by " + a.getAdministeredByName())
                                + ". Confirm only if this is a separate, prescribed dose.");
                    });
        }
        Encounter e = p.getEncounter();
        MedicationAdministration a = new MedicationAdministration();
        a.setTenantId(scope.tenantId());
        a.setHospitalId(scope.hospitalId());
        a.setItem(item);
        a.setPrescriptionId(p.getId());
        a.setEncounterId(e.getId());
        a.setAdmissionId(r.admissionId() != null ? r.admissionId() : e.getAdmissionId());
        a.setPatientId(p.getPatientId());
        a.setOutcome(r.outcome());
        a.setAdministeredAt(at);
        a.setDoseGiven(blankToNull(r.doseGiven() == null ? (r.outcome() == AdministrationOutcome.GIVEN ? item.getDose() : null) : r.doseGiven()));
        a.setRoute(blankToNull(r.route() == null && item.getRoute() != null ? item.getRoute().name() : r.route()));
        a.setReason(blankToNull(r.reason()));
        a.setNotes(blankToNull(r.notes()));
        a.setAdministeredBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        a.setAdministeredByName(ActorResolver.currentDisplayName());
        administrations.save(a);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "MEDICATION_" + r.outcome().name(),
                "MedicationAdministration", a.getId(), a.getPatientId(), item.getMedicineName());
        return view(a);
    }

    @Transactional
    public AdministrationView enteredInError(UUID administrationId, String reason) {
        Scope scope = scopes.hospitalScope();
        MedicationAdministration a = administrations.findByIdAndTenantIdAndHospitalId(administrationId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Chart entry"));
        CurrentActor actor = scope.actor();
        UUID me = actor.staffId() != null ? actor.staffId() : actor.userId();
        if (!a.getAdministeredBy().equals(me) && !actor.has("treatment.encounter.override")) {
            throw new ScopeViolationException("NOT_ENTRY_AUTHOR", "Only the person who made this entry can mark it as entered in error.");
        }
        if (a.getEnteredInErrorAt() != null) {
            throw new InvalidStateTransitionException("ALREADY_IN_ERROR", "This entry is already marked as entered in error.");
        }
        a.setEnteredInErrorAt(Instant.now());
        a.setEnteredInErrorBy(me);
        a.setEnteredInErrorReason(reason.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "MEDICATION_ENTRY_IN_ERROR",
                "MedicationAdministration", a.getId(), a.getPatientId(), reason.trim());
        if (nursingCare != null && a.getDoseTaskId() != null) {
            administrations.saveAndFlush(a);
            nursingCare.reopen(scope, a.getDoseTaskId()); // the scheduled dose is due again and can be charted correctly
        }
        return view(a);
    }

    private static AdministrationView view(MedicationAdministration a) {
        return new AdministrationView(a.getId(), a.getItem().getId(), a.getOutcome(), a.getAdministeredAt(), a.getDoseGiven(), a.getRoute(),
                a.getReason(), a.getNotes(), a.getAdministeredByName(), a.getEnteredInErrorAt(), a.getEnteredInErrorReason(),
                a.getDoseTaskId(), a.getIdentification());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

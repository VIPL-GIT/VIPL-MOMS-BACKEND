package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.AccessDecision;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.WardPatient;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.AdmissionCare;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.Buckets;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.DoseTaskView;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.Identification;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionEventRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionEventView;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionView;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.OpenCare;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.OrderLine;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.PatientCare;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.RecordDoseRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.StartInfusionRequest;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.TaskCounts;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.WardOption;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.Worklist;
import com.tattvamedha.moms.treatment.entity.Infusion;
import com.tattvamedha.moms.treatment.entity.InfusionEvent;
import com.tattvamedha.moms.treatment.entity.MedicationAdministration;
import com.tattvamedha.moms.treatment.entity.MedicationDoseTask;
import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus;
import com.tattvamedha.moms.treatment.entity.enums.InfusionEventType;
import com.tattvamedha.moms.treatment.entity.enums.InfusionStatus;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
import com.tattvamedha.moms.treatment.repository.InfusionEventRepository;
import com.tattvamedha.moms.treatment.repository.InfusionRepository;
import com.tattvamedha.moms.treatment.repository.MedicationAdministrationRepository;
import com.tattvamedha.moms.treatment.repository.MedicationDoseTaskRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionItemRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ward nursing queue built from the doctor's active orders.
 *
 * <ul>
 *   <li>An inpatient medicine line with administration times becomes one dose task per due time
 *       ({@code medication_dose_tasks}, unique per line and time). Lines without times are shown as needing the
 *       doctor's attention; the system never invents a schedule.</li>
 *   <li>Tasks belong to the admission. Who sees them is decided when the worklist is read: the nurses covering the
 *       patient's <em>current</em> ward now (admission-service). A transfer or a shift change therefore moves the
 *       visible queue without copying anything.</li>
 *   <li>Recording a dose locks the task row, checks the order is still active, the nurse covers the ward now, the
 *       version they saw is current, and writes exactly one chart entry (unique per task, and per retry key).</li>
 *   <li>Stopping or holding an order cancels its doses that were not yet charted; charted doses stay.</li>
 * </ul>
 */
@Slf4j
@Service
public class NursingCareService {

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    /** A dose may be given this long before it is due. */
    static final Duration EARLY_WINDOW = Duration.ofMinutes(60);
    /** After this, a scheduled dose shows as overdue (it is never marked missed automatically). */
    static final Duration OVERDUE_AFTER = Duration.ofMinutes(60);
    /** "I am handling this" lasts this long unless the nurse records or releases it. */
    static final Duration CLAIM_TTL = Duration.ofMinutes(10);
    static final Duration HORIZON = Duration.ofHours(24);
    static final Duration LOOKBACK = Duration.ofHours(72);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZONE);
    private static final Set<InfusionStatus> OPEN = EnumSet.of(InfusionStatus.RUNNING, InfusionStatus.PAUSED);

    private final MedicationDoseTaskRepository tasks;
    private final PrescriptionItemRepository items;
    private final MedicationAdministrationRepository administrations;
    private final InfusionRepository infusions;
    private final InfusionEventRepository infusionEvents;
    private final NursingAccessClient access;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private Clock clock = Clock.systemUTC();

    public NursingCareService(MedicationDoseTaskRepository tasks, PrescriptionItemRepository items,
                              MedicationAdministrationRepository administrations, InfusionRepository infusions,
                              InfusionEventRepository infusionEvents, NursingAccessClient access, ScopeResolver scopes,
                              AuditPublisher audit) {
        this.tasks = tasks;
        this.items = items;
        this.administrations = administrations;
        this.infusions = infusions;
        this.infusionEvents = infusionEvents;
        this.access = access;
        this.scopes = scopes;
        this.audit = audit;
    }

    /** Tests advance time for multi-day scenarios; nothing is backdated. */
    public void useClock(Clock c) {
        this.clock = c;
    }

    Instant now() {
        return clock.instant();
    }

    // ================================================================== schedule

    /** "08:00, 20:00" → sorted distinct times; rejects anything that is not a clock time. */
    public static List<LocalTime> parseTimes(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        TreeSet<LocalTime> out = new TreeSet<>();
        for (String part : text.split("[,;\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                out.add(LocalTime.parse(part.length() == 4 ? "0" + part : part));
            } catch (DateTimeParseException e) {
                throw new BusinessRuleException("ADMINISTRATION_TIME_INVALID", "'" + part + "' is not a time. Use 24-hour times such as 08:00, 20:00.");
            }
        }
        if (out.size() > 24) {
            throw new BusinessRuleException("TOO_MANY_TIMES", "At most 24 administration times a day.");
        }
        return List.copyOf(out);
    }

    public static String formatTimes(List<LocalTime> times) {
        return times.stream().map(t -> t.format(DateTimeFormatter.ofPattern("HH:mm"))).collect(Collectors.joining(","));
    }

    static boolean schedulable(PrescriptionItem i) {
        return i.getDiscontinuedAt() == null && i.getHeldAt() == null && !i.isPrn() && !i.isInfusion()
                && i.getAdministrationTimes() != null && !i.getAdministrationTimes().isBlank()
                && i.getPrescription().getStatus() != PrescriptionStatus.CANCELLED;
    }

    /** Due instants of a line in [from, to): each listed clock time of each day, within the order's start and stop. */
    static List<Instant> dueTimes(PrescriptionItem i, Instant from, Instant to) {
        Instant start = i.getStartAt() != null ? i.getStartAt() : i.getPrescription().getIssuedAt();
        Instant lo = start.isAfter(from) ? start : from;
        Instant hi = i.getStopAt() != null && i.getStopAt().isBefore(to) ? i.getStopAt() : to;
        List<Instant> out = new ArrayList<>();
        if (!lo.isBefore(hi)) {
            return out;
        }
        List<LocalTime> times = parseTimes(i.getAdministrationTimes());
        for (LocalDate d = lo.atZone(ZONE).toLocalDate(); !d.atStartOfDay(ZONE).toInstant().isAfter(hi); d = d.plusDays(1)) {
            for (LocalTime t : times) {
                Instant at = d.atTime(t).atZone(ZONE).toInstant();
                if (!at.isBefore(lo) && at.isBefore(hi)) {
                    out.add(at);
                }
            }
        }
        return out;
    }

    /**
     * Makes sure every active, scheduled line of these admissions has its dose tasks from the lookback to the horizon.
     * Idempotent and safe under concurrency (insert … on conflict do nothing).
     */
    @Transactional
    public void ensureScheduled(UUID tenantId, UUID hospitalId, Map<UUID, UUID> admissionByEncounter, Collection<UUID> admissionIds) {
        if (admissionIds.isEmpty()) {
            return;
        }
        Instant now = now();
        Instant from = now.minus(LOOKBACK);
        Instant to = now.plus(HORIZON);
        for (PrescriptionItem i : items.forAdmissions(tenantId, hospitalId, admissionIds, admissionByEncounter.keySet().isEmpty()
                ? List.of(new UUID(0, 0)) : admissionByEncounter.keySet())) {
            if (!schedulable(i)) {
                continue;
            }
            UUID admission = admissionOf(i, admissionByEncounter);
            if (admission == null) {
                continue;
            }
            Set<Instant> existing = new HashSet<>(tasks.dueTimes(i.getId(), from, to));
            for (Instant due : dueTimes(i, from, to)) {
                if (!existing.contains(due)) {
                    tasks.insertIfAbsent(UUID.randomUUID(), tenantId, hospitalId, i.getId(), i.getPrescription().getId(),
                            i.getPrescription().getEncounter().getId(), admission, i.getPrescription().getPatientId(), due);
                }
            }
        }
    }

    private static UUID admissionOf(PrescriptionItem i, Map<UUID, UUID> admissionByEncounter) {
        UUID a = i.getPrescription().getEncounter().getAdmissionId();
        return a != null ? a : admissionByEncounter.get(i.getPrescription().getEncounter().getId());
    }

    // ================================================================== worklist

    /** The signed-in nurse's ward queue: every patient of the wards they cover now, with doses, infusions and alerts. */
    @Transactional
    public Worklist worklist(UUID wardId) {
        Scope scope = scopes.hospitalScope();
        List<WardPatient> patients = access.coveredPatients(scope, wardId);
        Instant now = now();
        if (patients.isEmpty()) {
            return new Worklist(now, false, List.of(), new Buckets(0, 0, 0, 0, 0, 0, 0, 0), List.of());
        }
        Map<UUID, UUID> byEncounter = new HashMap<>();
        patients.stream().filter(p -> p.encounterId() != null).forEach(p -> byEncounter.put(p.encounterId(), p.admissionId()));
        List<UUID> ids = patients.stream().map(WardPatient::admissionId).toList();
        ensureScheduled(scope.tenantId(), scope.hospitalId(), byEncounter, ids);

        List<MedicationDoseTask> window = tasks.inWindow(scope.tenantId(), scope.hospitalId(), ids, now.minus(Duration.ofHours(24)), now.plus(Duration.ofHours(12)));
        Map<UUID, List<DoseTaskView>> doses = window.stream().map(t -> view(t, now)).collect(Collectors.groupingBy(DoseTaskView::admissionId,
                LinkedHashMap::new, Collectors.toList()));
        Map<UUID, List<InfusionView>> running = infusionViews(scope, ids, true).stream()
                .collect(Collectors.groupingBy(InfusionView::admissionId));
        List<PrescriptionItem> lines = items.forAdmissions(scope.tenantId(), scope.hospitalId(), ids,
                byEncounter.isEmpty() ? List.of(new UUID(0, 0)) : byEncounter.keySet());
        Map<UUID, List<PrescriptionItem>> linesByAdmission = new HashMap<>();
        for (PrescriptionItem i : lines) {
            UUID a = admissionOf(i, byEncounter);
            if (a != null) {
                linesByAdmission.computeIfAbsent(a, k -> new ArrayList<>()).add(i);
            }
        }

        List<PatientCare> out = new ArrayList<>();
        long dueNow = 0, upcoming = 0, inProgress = 0, completed = 0, held = 0, overdue = 0, attention = 0, activeInf = 0;
        for (WardPatient p : patients) {
            List<DoseTaskView> d = doses.getOrDefault(p.admissionId(), List.of());
            List<InfusionView> inf = running.getOrDefault(p.admissionId(), List.of());
            Set<UUID> runningItems = inf.stream().map(InfusionView::prescriptionItemId).collect(Collectors.toSet());
            List<OrderLine> toStart = new ArrayList<>();
            List<OrderLine> prn = new ArrayList<>();
            List<OrderLine> warn = new ArrayList<>();
            for (PrescriptionItem i : linesByAdmission.getOrDefault(p.admissionId(), List.of())) {
                if (i.getDiscontinuedAt() != null) {
                    if (runningItems.contains(i.getId())) {
                        warn.add(line(i, "Order stopped by the doctor — stop the running infusion."));
                    }
                    continue;
                }
                if (i.getHeldAt() != null) {
                    warn.add(line(i, "On hold: " + i.getHoldReason()));
                } else if (i.isInfusion()) {
                    if (!runningItems.contains(i.getId())) {
                        toStart.add(line(i, null));
                    }
                } else if (i.isPrn()) {
                    prn.add(line(i, null));
                } else if (i.getAdministrationTimes() == null || i.getAdministrationTimes().isBlank()) {
                    if (i.getPrescription().getEncounter().getAdmissionId() != null) {
                        warn.add(line(i, "No administration times on this order — ask the doctor to add them."));
                    }
                }
            }
            for (DoseTaskView v : d) {
                switch (v.bucket()) {
                    case "DUE_NOW" -> dueNow++;
                    case "UPCOMING" -> upcoming++;
                    case "IN_PROGRESS" -> inProgress++;
                    case "OVERDUE" -> overdue++;
                    case "HELD" -> held++;
                    case "COMPLETED" -> completed++;
                    default -> { }
                }
            }
            attention += warn.size();
            activeInf += inf.size();
            out.add(new PatientCare(p.admissionId(), p.admissionNumber(), p.patientId(), p.patientName(), p.patientUhid(), p.wardId(),
                    p.wardName(), p.roomNumber(), p.bedNumber(), p.attendingDoctorName(), p.wristbandActive(), d, inf, toStart, prn, warn));
        }
        Map<UUID, String> wardNames = new LinkedHashMap<>();
        patients.forEach(p -> wardNames.putIfAbsent(p.wardId(), p.wardName()));
        return new Worklist(now, true, wardNames.entrySet().stream().map(e -> new WardOption(e.getKey(), e.getValue())).toList(),
                new Buckets(dueNow, upcoming, inProgress, completed, held, overdue, attention, activeInf), out);
    }

    private static OrderLine line(PrescriptionItem i, String attention) {
        return new OrderLine(i.getId(), i.getPrescription().getId(), i.getMedicineName(), i.getDose(),
                i.getRoute() == null ? null : i.getRoute().name(), i.getFrequency(), i.getInstructions(), i.getInfusionRate(),
                i.getInfusionVolume(), i.isPrn(), i.getPrnInstructions(), attention);
    }

    DoseTaskView view(MedicationDoseTask t, Instant now) {
        PrescriptionItem i = t.getItem();
        boolean claimed = t.getStatus() == DoseTaskStatus.SCHEDULED && t.getClaimedBy() != null && t.getClaimedAt() != null
                && t.getClaimedAt().plus(CLAIM_TTL).isAfter(now);
        String bucket = switch (t.getStatus()) {
            case GIVEN, REFUSED, MISSED -> "COMPLETED";
            case HELD -> "HELD";
            case CANCELLED -> "CANCELLED";
            case SCHEDULED -> claimed ? "IN_PROGRESS"
                    : t.getDueAt().isBefore(now.minus(OVERDUE_AFTER)) ? "OVERDUE"
                    : t.getDueAt().isAfter(now.plus(Duration.ofMinutes(30))) ? "UPCOMING" : "DUE_NOW";
        };
        return new DoseTaskView(t.getId(), t.getVersion(), t.getAdmissionId(), t.getPatientId(), i.getId(), t.getPrescriptionId(),
                i.getMedicineName(), i.getStrength(), i.getDosageForm(), i.getDose(), i.getRoute() == null ? null : i.getRoute().name(),
                i.getFrequency(), i.getInstructions(), t.getDueAt(), t.getStatus(), bucket, claimed ? t.getClaimedByName() : null,
                claimed ? t.getClaimedAt() : null, t.getCompletedByName(), t.getCompletedAt(), t.getAdministrationId(), t.getCancelReason());
    }

    // ================================================================== recording a dose

    private AccessDecision requireCare(Scope scope, UUID admissionId) {
        AccessDecision d = access.access(scope, admissionId);
        if (!d.active()) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This patient is no longer admitted; nothing more can be charted.");
        }
        if (!d.covered()) {
            throw new ScopeViolationException("NOT_ON_WARD_COVERAGE", "You are not on duty for "
                    + (d.wardName() == null ? "this patient's ward" : d.wardName())
                    + ". Only nurses covering the patient's current ward can act; ask the ward in-charge.");
        }
        return d;
    }

    private static void requireIdentification(Identification id) {
        if (id == null) {
            throw new BusinessRuleException("IDENTIFICATION_REQUIRED", "Scan the patient's wristband, or identify the patient manually with a reason.");
        }
        if ("MANUAL".equals(id.method()) && (id.manualReason() == null || id.manualReason().isBlank())) {
            throw new BusinessRuleException("MANUAL_REASON_REQUIRED", "Say why the wristband could not be scanned.");
        }
    }

    private static UUID me(CurrentActor a) {
        return a.staffId() != null ? a.staffId() : a.userId();
    }

    /** "I am handling this": others see who is on it; the marker expires after {@link #CLAIM_TTL}. */
    @Transactional
    public DoseTaskView claim(UUID taskId) {
        Scope scope = scopes.hospitalScope();
        MedicationDoseTask t = tasks.lockById(taskId, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Dose"));
        requireCare(scope, t.getAdmissionId());
        Instant now = now();
        requireOpen(t);
        UUID me = me(scope.actor());
        if (t.getClaimedBy() != null && !t.getClaimedBy().equals(me) && t.getClaimedAt().plus(CLAIM_TTL).isAfter(now)) {
            throw new InvalidStateTransitionException("DOSE_BEING_HANDLED", t.getClaimedByName() + " is giving this dose now (since "
                    + CLOCK.format(t.getClaimedAt()) + ").");
        }
        t.setClaimedBy(me);
        t.setClaimedByName(ActorResolver.currentDisplayName());
        t.setClaimedAt(now);
        tasks.saveAndFlush(t);
        return view(t, now);
    }

    @Transactional
    public DoseTaskView release(UUID taskId) {
        Scope scope = scopes.hospitalScope();
        MedicationDoseTask t = tasks.lockById(taskId, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Dose"));
        if (me(scope.actor()).equals(t.getClaimedBy())) {
            t.setClaimedBy(null);
            t.setClaimedByName(null);
            t.setClaimedAt(null);
            tasks.saveAndFlush(t);
        }
        return view(t, now());
    }

    private static void requireOpen(MedicationDoseTask t) {
        if (t.getStatus() == DoseTaskStatus.CANCELLED) {
            throw new InvalidStateTransitionException("DOSE_NO_LONGER_DUE", "This dose is no longer due: "
                    + (t.getCancelReason() == null ? "the order changed." : t.getCancelReason()) + " Reload the worklist.");
        }
        if (t.getStatus() != DoseTaskStatus.SCHEDULED) {
            throw new InvalidStateTransitionException("DOSE_ALREADY_RECORDED", "This dose was already recorded as "
                    + t.getStatus().name().toLowerCase(Locale.ROOT) + " by " + t.getCompletedByName() + " at "
                    + CLOCK.format(t.getCompletedAt()) + ".");
        }
    }

    /**
     * Records the outcome of one scheduled dose. Exactly one chart entry per dose: the task row is locked, its state
     * and version are checked, and the chart table is unique per task (the database refuses a second entry even if
     * two requests race). A retry with the same idempotency key returns the first result.
     */
    @Transactional
    public DoseTaskView record(UUID taskId, RecordDoseRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.idempotencyKey() != null && !r.idempotencyKey().isBlank()) {
            var previous = administrations.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), r.idempotencyKey());
            if (previous.isPresent()) {
                if (!taskId.equals(previous.get().getDoseTaskId())) {
                    throw new BusinessRuleException("IDEMPOTENCY_KEY_REUSED", "This request key was already used for another dose.");
                }
                MedicationDoseTask done = tasks.findByIdAndTenantIdAndHospitalId(taskId, scope.tenantId(), scope.hospitalId()).orElseThrow();
                return view(done, now()); // same request retried: same answer, no second entry
            }
        }
        MedicationDoseTask t = tasks.lockById(taskId, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Dose"));
        requireOpen(t);
        Instant now = now();
        UUID me = me(scope.actor());
        if (t.getClaimedBy() != null && !t.getClaimedBy().equals(me) && t.getClaimedAt().plus(CLAIM_TTL).isAfter(now)) {
            throw new InvalidStateTransitionException("DOSE_BEING_HANDLED", t.getClaimedByName() + " is giving this dose now. Check with them before recording it.");
        }
        if (r.expectedVersion() != null && r.expectedVersion() != t.getVersion()) {
            throw new InvalidStateTransitionException("DOSE_CHANGED", "This dose changed since you opened it. Reload the worklist and check it again.");
        }
        PrescriptionItem i = t.getItem();
        Prescription p = i.getPrescription();
        if (p.getStatus() == PrescriptionStatus.CANCELLED || i.getDiscontinuedAt() != null) {
            throw new InvalidStateTransitionException("ORDER_NOT_ACTIVE", i.getMedicineName() + " was stopped by the doctor. Do not give it.");
        }
        if (i.getHeldAt() != null) {
            throw new InvalidStateTransitionException("ORDER_ON_HOLD", i.getMedicineName() + " is on hold: " + i.getHoldReason());
        }
        requireCare(scope, t.getAdmissionId());
        requireIdentification(r.identification());
        if (r.outcome() != AdministrationOutcome.GIVEN && (r.reason() == null || r.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED", "Say why the dose was " + r.outcome().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (r.outcome() == AdministrationOutcome.GIVEN) {
            if (now.isBefore(t.getDueAt().minus(EARLY_WINDOW))) {
                throw new BusinessRuleException("DOSE_NOT_YET_DUE", "This dose is due at " + CLOCK.format(t.getDueAt())
                        + ". It can be given from " + CLOCK.format(t.getDueAt().minus(EARLY_WINDOW)) + ".");
            }
            if (r.doseGiven() != null && !r.doseGiven().isBlank() && !normal(r.doseGiven()).equals(normal(i.getDose()))) {
                throw new BusinessRuleException("DOSE_DIFFERS_FROM_ORDER", "The ordered dose is " + i.getDose()
                        + ". Give the ordered dose, or ask the doctor to change the order.");
            }
            if (r.route() != null && !r.route().isBlank() && i.getRoute() != null && !r.route().equalsIgnoreCase(i.getRoute().name())) {
                throw new BusinessRuleException("ROUTE_DIFFERS_FROM_ORDER", "The ordered route is " + i.getRoute().name()
                        + ". Use the ordered route, or ask the doctor to change the order.");
            }
        }
        MedicationAdministration a = new MedicationAdministration();
        a.setTenantId(scope.tenantId());
        a.setHospitalId(scope.hospitalId());
        a.setItem(i);
        a.setPrescriptionId(p.getId());
        a.setEncounterId(p.getEncounter().getId());
        a.setAdmissionId(t.getAdmissionId());
        a.setPatientId(t.getPatientId());
        a.setOutcome(r.outcome());
        a.setAdministeredAt(now);
        a.setDoseGiven(r.outcome() == AdministrationOutcome.GIVEN ? i.getDose() : null);
        a.setRoute(i.getRoute() == null ? null : i.getRoute().name());
        a.setReason(blank(r.reason()));
        String idNote = "MANUAL".equals(r.identification().method())
                ? "Identified manually: " + r.identification().manualReason().trim() : null;
        a.setNotes(join(idNote, blank(r.notes())));
        a.setAdministeredBy(me);
        a.setAdministeredByName(ActorResolver.currentDisplayName());
        a.setDoseTaskId(t.getId());
        a.setIdempotencyKey(blank(r.idempotencyKey()));
        a.setIdentification(r.identification().method());
        administrations.saveAndFlush(a); // unique (dose_task_id): a racing second entry fails here
        t.setStatus(switch (r.outcome()) {
            case GIVEN -> DoseTaskStatus.GIVEN;
            case HELD -> DoseTaskStatus.HELD;
            case REFUSED -> DoseTaskStatus.REFUSED;
            case MISSED -> DoseTaskStatus.MISSED;
        });
        t.setAdministrationId(a.getId());
        t.setCompletedBy(me);
        t.setCompletedByName(a.getAdministeredByName());
        t.setCompletedAt(now);
        t.setClaimedBy(null);
        t.setClaimedByName(null);
        t.setClaimedAt(null);
        tasks.saveAndFlush(t);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "MEDICATION_" + r.outcome().name(),
                "MedicationAdministration", a.getId(), a.getPatientId(), i.getMedicineName() + " due " + CLOCK.format(t.getDueAt())
                        + " · " + r.identification().method());
        return view(t, now);
    }

    private static String normal(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    // ================================================================== order lifecycle

    /** The doctor stopped a medicine: doses not yet charted are cancelled; charted doses and running infusions stay visible. */
    @Transactional
    public int onDiscontinued(UUID itemId, String reason) {
        return tasks.cancelOpen(itemId, Instant.EPOCH, now(), "Order stopped: " + reason);
    }

    @Transactional
    public int onHeld(UUID itemId, String reason) {
        return tasks.cancelOpen(itemId, now().minus(OVERDUE_AFTER), now(), "On hold: " + reason);
    }

    @Transactional
    public int onResumed(UUID itemId) {
        return tasks.restoreHeld(itemId, now().minus(OVERDUE_AFTER));
    }

    /** A chart entry for this dose was marked entered in error: the dose is open again (unless the order has ended). */
    @Transactional
    public void reopen(Scope scope, UUID taskId) {
        tasks.lockById(taskId, scope.tenantId(), scope.hospitalId()).ifPresent(t -> {
            PrescriptionItem i = t.getItem();
            boolean active = i.getDiscontinuedAt() == null && i.getHeldAt() == null && i.getPrescription().getStatus() != PrescriptionStatus.CANCELLED;
            t.setStatus(active ? DoseTaskStatus.SCHEDULED : DoseTaskStatus.CANCELLED);
            t.setCancelReason(active ? null : "Order no longer active");
            t.setCancelledAt(active ? null : now());
            t.setAdministrationId(null);
            t.setCompletedBy(null);
            t.setCompletedByName(null);
            t.setCompletedAt(null);
            tasks.saveAndFlush(t);
        });
    }

    /** Admission closed (discharge or cancellation): nothing more is due. */
    @Transactional
    public int onAdmissionClosed(UUID tenantId, UUID hospitalId, UUID admissionId, String reason) {
        return tasks.cancelOpenForAdmission(tenantId, hospitalId, admissionId, now(), reason);
    }

    @Transactional(readOnly = true)
    public OpenCare openCare(UUID tenantId, UUID hospitalId, UUID admissionId) {
        return new OpenCare(infusions.countByTenantIdAndHospitalIdAndAdmissionIdAndStatusIn(tenantId, hospitalId, admissionId, OPEN),
                tasks.countByTenantIdAndHospitalIdAndAdmissionIdAndStatus(tenantId, hospitalId, admissionId, DoseTaskStatus.SCHEDULED));
    }

    @Transactional(readOnly = true)
    public Map<UUID, TaskCounts> counts(UUID tenantId, UUID hospitalId, List<UUID> admissionIds) {
        Instant now = now();
        Map<UUID, long[]> c = new HashMap<>();
        for (MedicationDoseTask t : tasks.inWindow(tenantId, hospitalId, admissionIds, now.minus(Duration.ofHours(24)), now.plus(Duration.ofHours(12)))) {
            if (t.getStatus() != DoseTaskStatus.SCHEDULED) {
                continue;
            }
            long[] x = c.computeIfAbsent(t.getAdmissionId(), k -> new long[4]);
            if (t.getDueAt().isBefore(now.minus(OVERDUE_AFTER))) {
                x[1]++;
            } else if (t.getDueAt().isAfter(now.plus(Duration.ofMinutes(30)))) {
                x[2]++;
            } else {
                x[0]++;
            }
        }
        for (Infusion i : infusions.forAdmissions(tenantId, hospitalId, admissionIds)) {
            if (OPEN.contains(i.getStatus())) {
                c.computeIfAbsent(i.getAdmissionId(), k -> new long[4])[3]++;
            }
        }
        Map<UUID, TaskCounts> out = new HashMap<>();
        c.forEach((k, v) -> out.put(k, new TaskCounts(v[0], v[1], v[2], v[3])));
        return out;
    }

    // ================================================================== infusions

    /** Starts an infusion ordered on an active line. One open infusion per line: a shift change never creates a second. */
    @Transactional
    public InfusionView startInfusion(UUID itemId, StartInfusionRequest r) {
        Scope scope = scopes.hospitalScope();
        PrescriptionItem i = items.findByIdAndTenantIdAndHospitalId(itemId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Order line"));
        if (r.idempotencyKey() != null && !r.idempotencyKey().isBlank()) {
            var prev = infusionEvents.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), r.idempotencyKey());
            if (prev.isPresent()) {
                return infusionView(prev.get().getInfusion(), true);
            }
        }
        if (!i.isInfusion()) {
            throw new BusinessRuleException("NOT_AN_INFUSION_ORDER", i.getMedicineName() + " is not ordered as an infusion.");
        }
        if (i.getDiscontinuedAt() != null || i.getPrescription().getStatus() == PrescriptionStatus.CANCELLED) {
            throw new InvalidStateTransitionException("ORDER_NOT_ACTIVE", i.getMedicineName() + " was stopped by the doctor.");
        }
        if (i.getHeldAt() != null) {
            throw new InvalidStateTransitionException("ORDER_ON_HOLD", i.getMedicineName() + " is on hold: " + i.getHoldReason());
        }
        UUID admission = i.getPrescription().getEncounter().getAdmissionId();
        if (admission == null) {
            throw new BusinessRuleException("NOT_AN_INPATIENT_ORDER", "Infusions are started for inpatient orders.");
        }
        requireCare(scope, admission);
        requireIdentification(r.identification());
        infusions.findFirstByItem_IdAndStatusIn(i.getId(), OPEN).ifPresent(x -> {
            throw new InvalidStateTransitionException("INFUSION_ALREADY_RUNNING", i.getMedicineName() + " is already running (started "
                    + CLOCK.format(x.getStartedAt()) + " by " + x.getStartedByName() + "). Continue monitoring it instead.");
        });
        Instant now = now();
        Infusion inf = new Infusion();
        inf.setTenantId(scope.tenantId());
        inf.setHospitalId(scope.hospitalId());
        inf.setItem(i);
        inf.setPrescriptionId(i.getPrescription().getId());
        inf.setAdmissionId(admission);
        inf.setPatientId(i.getPrescription().getPatientId());
        inf.setStatus(InfusionStatus.RUNNING);
        inf.setStartedAt(now);
        inf.setStartedBy(me(scope.actor()));
        inf.setStartedByName(ActorResolver.currentDisplayName());
        infusions.saveAndFlush(inf); // partial unique index: one open infusion per order line
        String idNote = "MANUAL".equals(r.identification().method()) ? "Identified manually: " + r.identification().manualReason().trim() : null;
        event(scope, inf, InfusionEventType.STARTED, r.rateObserved(), null, r.siteCondition(), join(idNote, blank(r.note())), r.idempotencyKey(), now);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "INFUSION_STARTED", "Infusion", inf.getId(),
                inf.getPatientId(), i.getMedicineName());
        return infusionView(inf, true);
    }

    @Transactional
    public InfusionView infusionEvent(UUID infusionId, InfusionEventRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.idempotencyKey() != null && !r.idempotencyKey().isBlank()) {
            var prev = infusionEvents.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), r.idempotencyKey());
            if (prev.isPresent()) {
                return infusionView(prev.get().getInfusion(), true);
            }
        }
        Infusion inf = infusions.lockById(infusionId, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Infusion"));
        if (!OPEN.contains(inf.getStatus())) {
            throw new InvalidStateTransitionException("INFUSION_ENDED", "This infusion has ended (" + inf.getStatus().name().toLowerCase(Locale.ROOT) + ").");
        }
        if (r.expectedVersion() != null && r.expectedVersion() != inf.getVersion()) {
            throw new InvalidStateTransitionException("INFUSION_CHANGED", "This infusion changed since you opened it. Reload and check it again.");
        }
        requireCare(scope, inf.getAdmissionId());
        PrescriptionItem i = inf.getItem();
        boolean stoppedOrder = i.getDiscontinuedAt() != null || i.getHeldAt() != null;
        InfusionEventType type = r.eventType();
        if (stoppedOrder && (type == InfusionEventType.RESUMED)) {
            throw new InvalidStateTransitionException("ORDER_NOT_ACTIVE", "The order was stopped or put on hold; the infusion cannot be resumed.");
        }
        Instant now = now();
        switch (type) {
            case STARTED -> throw new BusinessRuleException("ALREADY_STARTED", "This infusion is already started.");
            case MONITORED -> { }
            case PAUSED -> {
                if (inf.getStatus() != InfusionStatus.RUNNING) {
                    throw new InvalidStateTransitionException("NOT_RUNNING", "Only a running infusion can be paused.");
                }
                requireNote(r, "Say why the infusion was paused.");
                inf.setStatus(InfusionStatus.PAUSED);
            }
            case RESUMED -> {
                if (inf.getStatus() != InfusionStatus.PAUSED) {
                    throw new InvalidStateTransitionException("NOT_PAUSED", "Only a paused infusion can be resumed.");
                }
                inf.setStatus(InfusionStatus.RUNNING);
            }
            case COMPLETED, STOPPED -> {
                if (type == InfusionEventType.STOPPED) {
                    requireNote(r, "Say why the infusion was stopped.");
                }
                inf.setStatus(type == InfusionEventType.COMPLETED ? InfusionStatus.COMPLETED : InfusionStatus.STOPPED);
                inf.setEndedAt(now);
                inf.setEndedBy(me(scope.actor()));
                inf.setEndedByName(ActorResolver.currentDisplayName());
                inf.setEndReason(blank(r.note()));
            }
        }
        infusions.saveAndFlush(inf);
        event(scope, inf, type, r.rateObserved(), r.volumeInfused(), r.siteCondition(), blank(r.note()), r.idempotencyKey(), now);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "INFUSION_" + type.name(), "Infusion", inf.getId(),
                inf.getPatientId(), i.getMedicineName());
        return infusionView(inf, true);
    }

    private static void requireNote(InfusionEventRequest r, String message) {
        if (r.note() == null || r.note().isBlank()) {
            throw new BusinessRuleException("NOTE_REQUIRED", message);
        }
    }

    private void event(Scope scope, Infusion inf, InfusionEventType type, String rate, String volume, String site, String note,
                       String key, Instant at) {
        InfusionEvent e = new InfusionEvent();
        e.setTenantId(scope.tenantId());
        e.setHospitalId(scope.hospitalId());
        e.setInfusion(inf);
        e.setEventType(type);
        e.setEventAt(at);
        e.setRecordedBy(me(scope.actor()));
        e.setRecordedByName(ActorResolver.currentDisplayName());
        e.setRateObserved(blank(rate));
        e.setVolumeInfused(blank(volume));
        e.setSiteCondition(blank(site));
        e.setNote(note);
        e.setIdempotencyKey(blank(key));
        infusionEvents.saveAndFlush(e);
    }

    private List<InfusionView> infusionViews(Scope scope, Collection<UUID> admissionIds, boolean openOnly) {
        List<Infusion> list = infusions.forAdmissions(scope.tenantId(), scope.hospitalId(), admissionIds).stream()
                .filter(i -> !openOnly || OPEN.contains(i.getStatus())).toList();
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<InfusionEvent>> events = infusionEvents.findByInfusion_IdInOrderByEventAtAsc(list.stream().map(Infusion::getId).toList())
                .stream().collect(Collectors.groupingBy(e -> e.getInfusion().getId()));
        return list.stream().map(i -> infusionView(i, events.getOrDefault(i.getId(), List.of()))).toList();
    }

    private InfusionView infusionView(Infusion i, boolean loadEvents) {
        return infusionView(i, loadEvents ? infusionEvents.findByInfusion_IdInOrderByEventAtAsc(List.of(i.getId())) : List.of());
    }

    private static InfusionView infusionView(Infusion i, List<InfusionEvent> events) {
        PrescriptionItem item = i.getItem();
        Instant lastCheck = events.stream().map(InfusionEvent::getEventAt).max(Comparator.naturalOrder()).orElse(i.getStartedAt());
        return new InfusionView(i.getId(), i.getVersion(), i.getAdmissionId(), item.getId(), item.getMedicineName(), item.getInfusionRate(),
                item.getInfusionVolume(), i.getStatus(), i.getStartedAt(), i.getStartedByName(), i.getEndedAt(), i.getEndedByName(),
                i.getEndReason(), item.getDiscontinuedAt() == null && item.getHeldAt() == null, lastCheck,
                events.stream().map(e -> new InfusionEventView(e.getId(), e.getEventType(), e.getEventAt(), e.getRecordedByName(),
                        e.getRateObserved(), e.getVolumeInfused(), e.getSiteCondition(), e.getNote())).toList());
    }

    // ================================================================== doctor and chart view

    /** Scheduled doses (last 7 days to the next 24 hours) and infusions of one admission, with who did what and when. */
    @Transactional
    public AdmissionCare admissionCare(UUID admissionId, UUID admittingEncounterId) {
        Scope scope = scopes.hospitalScope();
        Map<UUID, UUID> byEncounter = admittingEncounterId == null ? Map.of() : Map.of(admittingEncounterId, admissionId);
        ensureScheduled(scope.tenantId(), scope.hospitalId(), byEncounter, List.of(admissionId));
        Instant now = now();
        List<DoseTaskView> doses = tasks.inWindow(scope.tenantId(), scope.hospitalId(), List.of(admissionId), now.minus(Duration.ofDays(7)),
                now.plus(HORIZON)).stream().map(t -> view(t, now)).toList();
        return new AdmissionCare(admissionId, doses, infusionViews(scope, List.of(admissionId), false));
    }

    // ================================================================== helpers

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String join(String a, String b) {
        String s = java.util.stream.Stream.of(a, b).filter(Objects::nonNull).collect(Collectors.joining(" · "));
        return s.isEmpty() ? null : s.length() > 1000 ? s.substring(0, 1000) : s;
    }
}

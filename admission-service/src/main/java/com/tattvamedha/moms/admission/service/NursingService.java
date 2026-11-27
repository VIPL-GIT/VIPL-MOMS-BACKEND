package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.dto.NursingDtos.AccessDecision;
import com.tattvamedha.moms.admission.dto.NursingDtos.AcknowledgeRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.CoverageRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.CoverageView;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverNoteRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverNoteView;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverRequest;
import com.tattvamedha.moms.admission.dto.NursingDtos.HandoverView;
import com.tattvamedha.moms.admission.dto.NursingDtos.MyCoverage;
import com.tattvamedha.moms.admission.dto.NursingDtos.OnDuty;
import com.tattvamedha.moms.admission.dto.NursingDtos.StaffingOverview;
import com.tattvamedha.moms.admission.dto.NursingDtos.TaskCounts;
import com.tattvamedha.moms.admission.dto.NursingDtos.WardPatient;
import com.tattvamedha.moms.admission.dto.NursingDtos.WardRef;
import com.tattvamedha.moms.admission.dto.NursingDtos.WardStaffing;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.NursingCoverage;
import com.tattvamedha.moms.admission.entity.NursingHandover;
import com.tattvamedha.moms.admission.entity.NursingHandoverNote;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.CoverageRole;
import com.tattvamedha.moms.admission.entity.enums.CoverageType;
import com.tattvamedha.moms.admission.entity.enums.HandoverStatus;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WristbandStatus;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.AdmissionWristbandRepository;
import com.tattvamedha.moms.admission.repository.NursingCoverageRepository;
import com.tattvamedha.moms.admission.repository.NursingHandoverRepository;
import com.tattvamedha.moms.admission.repository.WardRepository;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ward-based, shift-aware nursing.
 *
 * <p>Access is never stored on the patient. It is resolved at the moment of every action from: the signed-in staff
 * member → their coverage active <em>now</em> at this hospital → the wards it covers (or the whole hospital for
 * senior nurses and supervisors with {@code nursing.supervise}) → the admission's <em>current</em> ward → the
 * permission the action needs. When a shift ends, the next shift's coverage applies; the patient's record and every
 * completed entry (with its author) stay where they are.</p>
 *
 * <p>{@code nursing.coverage.exempt} lets physicians and rapid-response staff act on any ward without being on the
 * nursing roster; it is a separate, configurable permission, not a role check.</p>
 */
@Slf4j
@Service
public class NursingService {

    public static final String SUPERVISE = "nursing.supervise";
    public static final String COVERAGE_MANAGE = "nursing.coverage.manage";
    public static final String EXEMPT = "nursing.coverage.exempt";
    private static final Set<AdmissionStatus> ACTIVE = EnumSet.of(AdmissionStatus.ADMITTED, AdmissionStatus.DISCHARGE_INITIATED);
    private static final Duration MAX_SHIFT = Duration.ofHours(24);

    private final NursingCoverageRepository coverage;
    private final WardRepository wards;
    private final AdmissionRepository admissions;
    private final AdmissionWristbandRepository wristbands;
    private final NursingHandoverRepository handovers;
    private final ReferenceDataClient references;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private Clock clock = Clock.systemUTC();

    @Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    public NursingService(NursingCoverageRepository coverage, WardRepository wards, AdmissionRepository admissions,
                          AdmissionWristbandRepository wristbands, NursingHandoverRepository handovers,
                          ReferenceDataClient references, InternalServiceClient client, ScopeResolver scopes,
                          AuditPublisher audit) {
        this.coverage = coverage;
        this.wards = wards;
        this.admissions = admissions;
        this.wristbands = wristbands;
        this.handovers = handovers;
        this.references = references;
        this.client = client;
        this.scopes = scopes;
        this.audit = audit;
    }

    /** Tests move time (multi-day scenarios) without backdating anything. */
    public void useClock(Clock c) {
        this.clock = c;
    }

    public Instant now() {
        return clock.instant();
    }

    // ================================================================== access resolution

    /** The wards a staff member covers at {@code at}; {@code hospitalWide} only counts with the supervise permission. */
    public record Coverage(Set<UUID> wardIds, boolean hospitalWide, List<NursingCoverage> active) {
        public boolean covers(UUID wardId) {
            return hospitalWide || (wardId != null && wardIds.contains(wardId));
        }

        public boolean any() {
            return hospitalWide || !wardIds.isEmpty();
        }
    }

    public Coverage coverageOf(UUID tenantId, UUID hospitalId, UUID staffId, boolean supervise, Instant at) {
        if (staffId == null) {
            return new Coverage(Set.of(), false, List.of());
        }
        List<NursingCoverage> active = coverage.overlapping(tenantId, hospitalId, staffId, at, at.plusMillis(1)).stream()
                .filter(c -> c.activeAt(at)).toList();
        Set<UUID> ids = new LinkedHashSet<>();
        boolean wide = false;
        for (NursingCoverage c : active) {
            ids.addAll(c.getWardIds());
            wide |= c.isHospitalWide() && supervise;
        }
        return new Coverage(ids, wide, active);
    }

    /** Staff on duty now for a ward (ward cover and supervisors of that ward or of the whole hospital). */
    @Transactional(readOnly = true)
    public List<UUID> onDutyStaff(UUID tenantId, UUID hospitalId, UUID wardId) {
        Instant at = now();
        return coverage.inPeriod(tenantId, hospitalId, at, at.plusMillis(1)).stream()
                .filter(c -> c.activeAt(at) && (c.isHospitalWide() || c.getWardIds().contains(wardId)))
                .map(NursingCoverage::getStaffId).distinct().toList();
    }

    private Coverage myCoverage(Scope scope) {
        CurrentActor a = scope.actor();
        return coverageOf(scope.tenantId(), scope.hospitalId(), a.staffId(), a.has(SUPERVISE), now());
    }

    /**
     * Throws unless the signed-in person may record nursing care for this admission now. Used by every nursing action
     * of this service; treatment-service asks the same question through {@link #accessFor}.
     */
    public void requireCareAccess(Scope scope, Admission a) {
        if (scope.actor().has(EXEMPT)) {
            return;
        }
        if (!myCoverage(scope).covers(a.getWard() == null ? null : a.getWard().getId())) {
            throw notCovering(a.getWard());
        }
    }

    static ScopeViolationException notCovering(Ward w) {
        return new ScopeViolationException("NOT_ON_WARD_COVERAGE", "You are not on duty for "
                + (w == null ? "this patient's ward" : w.getName()) + ". Ask the ward in-charge to add you to the roster.");
    }

    /** Internal: may {@code staffId} act on this admission now? Read by treatment-service before charting a dose. */
    @Transactional(readOnly = true)
    public AccessDecision accessFor(UUID tenantId, UUID hospitalId, UUID staffId, boolean supervise, boolean exempt, UUID admissionId) {
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        UUID ward = a.getWard() == null ? null : a.getWard().getId();
        boolean covered = exempt || coverageOf(tenantId, hospitalId, staffId, supervise, now()).covers(ward);
        return new AccessDecision(a.getId(), a.getPatientId(), a.getEncounterId(), ward, a.getWard() == null ? null : a.getWard().getName(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(), a.getStatus().name(),
                ACTIVE.contains(a.getStatus()), covered);
    }

    /** Internal: the active admissions a staff member covers now (their ward worklist). */
    @Transactional(readOnly = true)
    public List<WardPatient> coveredPatients(UUID tenantId, UUID hospitalId, UUID staffId, boolean supervise, UUID wardFilter) {
        Coverage c = coverageOf(tenantId, hospitalId, staffId, supervise, now());
        return patientsOf(tenantId, hospitalId, c, wardFilter);
    }

    private List<WardPatient> patientsOf(UUID tenantId, UUID hospitalId, Coverage c, UUID wardFilter) {
        if (!c.any()) {
            return List.of();
        }
        Collection<UUID> wardIds = c.hospitalWide()
                ? wards.findByTenantIdAndHospitalIdAndStatusOrderByNameAsc(tenantId, hospitalId, WardStatus.ACTIVE).stream().map(Ward::getId).toList()
                : c.wardIds();
        if (wardFilter != null) {
            if (!wardIds.contains(wardFilter)) {
                return List.of();
            }
            wardIds = List.of(wardFilter);
        }
        if (wardIds.isEmpty()) {
            return List.of();
        }
        List<Admission> list = admissions.inWards(tenantId, hospitalId, wardIds, ACTIVE);
        Set<UUID> banded = new java.util.HashSet<>();
        for (Admission a : list) {
            wristbands.findByAdmission_IdAndStatus(a.getId(), WristbandStatus.ACTIVE).ifPresent(w -> banded.add(a.getId()));
        }
        return list.stream().map(a -> patient(a, banded.contains(a.getId()))).toList();
    }

    static WardPatient patient(Admission a, boolean banded) {
        return new WardPatient(a.getId(), a.getAdmissionNumber(), a.getPatientId(), a.getPatientName(), a.getPatientUhid(),
                a.getEncounterId(), a.getWard() == null ? null : a.getWard().getId(), a.getWard() == null ? null : a.getWard().getName(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getRoomNumber(),
                a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(), a.getStatus().name(),
                a.getAttendingDoctorName(), a.getAdmittedAt(), banded);
    }

    // ================================================================== my shift

    @Transactional(readOnly = true)
    public MyCoverage me() {
        Scope scope = scopes.hospitalScope();
        Coverage c = myCoverage(scope);
        UUID staff = scope.actor().staffId();
        Instant now = now();
        List<NursingCoverage> upcoming = staff == null ? List.of()
                : coverage.overlapping(scope.tenantId(), scope.hospitalId(), staff, now, now.plus(Duration.ofDays(7))).stream()
                .filter(x -> x.getStartsAt().isAfter(now)).limit(20).toList();
        Map<UUID, String> names = wardNames(scope);
        List<WardRef> covered = c.hospitalWide()
                ? names.entrySet().stream().map(e -> new WardRef(e.getKey(), e.getValue())).toList()
                : c.wardIds().stream().map(id -> new WardRef(id, names.getOrDefault(id, "Ward"))).toList();
        return new MyCoverage(c.any(), c.hospitalWide(), covered, c.active().stream().map(x -> view(x, names, now)).toList(),
                upcoming.stream().map(x -> view(x, names, now)).toList());
    }

    /** Patients of the wards the signed-in nurse covers now; nothing when off duty. */
    @Transactional(readOnly = true)
    public List<WardPatient> myPatients(UUID wardId) {
        Scope scope = scopes.hospitalScope();
        Coverage c = scope.actor().has(EXEMPT) && scope.actor().has(SUPERVISE)
                ? new Coverage(Set.of(), true, List.of()) : myCoverage(scope);
        return patientsOf(scope.tenantId(), scope.hospitalId(), c, wardId);
    }

    // ================================================================== roster

    @Transactional
    public List<CoverageView> schedule(CoverageRequest r) {
        Scope scope = scopes.hospitalScope();
        boolean wide = Boolean.TRUE.equals(r.hospitalWide());
        Set<UUID> wardIds = r.wardIds() == null ? new LinkedHashSet<>() : new LinkedHashSet<>(r.wardIds());
        if (wide && r.coverageRole() == CoverageRole.WARD_NURSE) {
            throw new BusinessRuleException("HOSPITAL_WIDE_NOT_ALLOWED", "Only senior nurses and supervisors can cover the whole hospital.");
        }
        if (!wide && wardIds.isEmpty()) {
            throw new BusinessRuleException("WARD_REQUIRED", "Choose at least one ward, or hospital-wide coverage for a supervisor.");
        }
        if (!r.endsAt().isAfter(r.startsAt())) {
            throw new BusinessRuleException("COVERAGE_PERIOD_INVALID", "The shift must end after it starts.");
        }
        if (Duration.between(r.startsAt(), r.endsAt()).compareTo(MAX_SHIFT) > 0) {
            throw new BusinessRuleException("COVERAGE_TOO_LONG", "A single coverage period can be at most 24 hours. Use Repeat for following days.");
        }
        Map<UUID, String> names = wardNames(scope);
        for (UUID w : wardIds) {
            if (!names.containsKey(w)) {
                throw new BusinessRuleException("WARD_NOT_IN_HOSPITAL", "A selected ward is not an active ward of this hospital.");
            }
        }
        var nurse = references.clinician(scope, r.staffId(), null, List.of("NURSE"));
        String substitute = r.substitutesForStaffId() == null ? null
                : references.clinician(scope, r.substitutesForStaffId(), null, List.of("NURSE")).displayName();
        String supervisor = r.supervisorStaffId() == null ? null
                : references.clinician(scope, r.supervisorStaffId(), null, List.of("NURSE")).displayName();
        CoverageType type = r.coverageType() == null ? CoverageType.REGULAR : r.coverageType();
        if (type == CoverageType.SUBSTITUTE && r.substitutesForStaffId() == null) {
            throw new BusinessRuleException("SUBSTITUTE_FOR_REQUIRED", "Choose the nurse being substituted.");
        }
        int days = r.repeatDays() == null ? 1 : r.repeatDays();
        List<NursingCoverage> created = new ArrayList<>();
        for (int d = 0; d < days; d++) {
            Instant from = r.startsAt().plus(Duration.ofDays(d));
            Instant to = r.endsAt().plus(Duration.ofDays(d));
            // A nurse cannot be on two rosters at once unless it is emergency or on-call cover.
            List<NursingCoverage> clash = coverage.overlapping(scope.tenantId(), scope.hospitalId(), r.staffId(), from, to);
            if (!clash.isEmpty() && type != CoverageType.EMERGENCY && type != CoverageType.ON_CALL) {
                NursingCoverage x = clash.get(0);
                throw new DuplicateResourceException("COVERAGE_OVERLAP", nurse.displayName() + " is already rostered for "
                        + x.getShiftName() + " (" + x.getStartsAt() + " – " + x.getEndsAt() + "). Change the times, or use emergency or on-call cover.");
            }
            NursingCoverage c = new NursingCoverage();
            c.setTenantId(scope.tenantId());
            c.setHospitalId(scope.hospitalId());
            c.setStaffId(nurse.staffId());
            c.setStaffName(nurse.displayName());
            c.setCoverageRole(r.coverageRole());
            c.setCoverageType(type);
            c.setHospitalWide(wide);
            c.setWardIds(new LinkedHashSet<>(wardIds));
            c.setShiftName(r.shiftName().trim());
            c.setStartsAt(from);
            c.setEndsAt(to);
            c.setSubstitutesForStaffId(r.substitutesForStaffId());
            c.setSubstitutesForName(substitute);
            c.setSupervisorStaffId(r.supervisorStaffId());
            c.setSupervisorName(supervisor);
            c.setNotes(blank(r.notes()));
            coverage.saveAndFlush(c);
            created.add(c);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "NURSING_COVERAGE_SCHEDULED", "NursingCoverage",
                created.get(0).getId(), null, nurse.displayName() + " " + r.coverageRole() + " ×" + days);
        Instant now = now();
        return created.stream().map(c -> view(c, names, now)).toList();
    }

    @Transactional
    public CoverageView cancelCoverage(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        NursingCoverage c = coverage.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Roster entry"));
        if (c.getCancelledAt() != null) {
            throw new InvalidStateTransitionException("COVERAGE_CANCELLED", "This roster entry is already cancelled.");
        }
        if (!c.getEndsAt().isAfter(now())) {
            throw new InvalidStateTransitionException("COVERAGE_ENDED", "This shift has already ended; it stays in the roster history.");
        }
        c.setCancelledAt(now());
        c.setCancelledBy(scope.actor().auditId());
        c.setCancelReason(reason.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "NURSING_COVERAGE_CANCELLED", "NursingCoverage",
                c.getId(), null, reason.trim());
        return view(c, wardNames(scope), now());
    }

    @Transactional(readOnly = true)
    public List<CoverageView> roster(Instant from, Instant to, UUID staffId, UUID wardId) {
        Scope scope = scopes.hospitalScope();
        Instant f = from == null ? now().minus(Duration.ofDays(1)) : from;
        Instant t = to == null ? f.plus(Duration.ofDays(7)) : to;
        if (Duration.between(f, t).compareTo(Duration.ofDays(62)) > 0) {
            throw new BusinessRuleException("PERIOD_TOO_LONG", "Show at most 62 days at a time.");
        }
        Map<UUID, String> names = wardNames(scope);
        Instant now = now();
        return coverage.history(scope.tenantId(), scope.hospitalId(), staffId, f, t).stream()
                .filter(c -> wardId == null || c.isHospitalWide() || c.getWardIds().contains(wardId))
                .map(c -> view(c, names, now)).toList();
    }

    /** Ward staffing now (or at a moment): who is on duty, where cover is missing, handovers waiting, task counts. */
    @Transactional(readOnly = true)
    public StaffingOverview staffing(Instant at) {
        Scope scope = scopes.hospitalScope();
        Instant when = at == null ? now() : at;
        List<Ward> active = wards.findByTenantIdAndHospitalIdAndStatusOrderByNameAsc(scope.tenantId(), scope.hospitalId(), WardStatus.ACTIVE);
        List<NursingCoverage> onDuty = coverage.inPeriod(scope.tenantId(), scope.hospitalId(), when, when.plusMillis(1)).stream()
                .filter(c -> c.activeAt(when)).toList();
        List<OnDuty> wide = onDuty.stream().filter(NursingCoverage::isHospitalWide).map(NursingService::duty).toList();
        List<Admission> patients = active.isEmpty() ? List.of()
                : admissions.inWards(scope.tenantId(), scope.hospitalId(), active.stream().map(Ward::getId).toList(), ACTIVE);
        Map<UUID, List<Admission>> byWard = patients.stream().collect(Collectors.groupingBy(a -> a.getWard().getId()));
        Map<UUID, TaskCounts> counts = taskCounts(scope, patients.stream().map(Admission::getId).toList());
        List<WardStaffing> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Ward w : active) {
            List<OnDuty> here = onDuty.stream().filter(c -> c.getWardIds().contains(w.getId())).map(NursingService::duty).toList();
            List<Admission> inWard = byWard.getOrDefault(w.getId(), List.of());
            boolean nurse = here.stream().anyMatch(d -> d.coverageRole() == CoverageRole.WARD_NURSE || d.coverageRole() == CoverageRole.SENIOR_NURSE);
            String status = nurse ? "COVERED" : !here.isEmpty() || !wide.isEmpty() ? "SUPERVISOR_ONLY" : "NO_COVER";
            if (!nurse && !inWard.isEmpty()) {
                warnings.add(w.getName() + " has " + inWard.size() + " patient(s) and no ward nurse on duty.");
            }
            long waiting = handovers.countByTenantIdAndHospitalIdAndWard_IdAndStatus(scope.tenantId(), scope.hospitalId(), w.getId(), HandoverStatus.SUBMITTED);
            Instant last = handovers.findByTenantIdAndHospitalIdAndWard_IdInAndHandedOverAtAfterOrderByHandedOverAtDesc(
                    scope.tenantId(), scope.hospitalId(), List.of(w.getId()), when.minus(Duration.ofDays(3)), PageRequest.of(0, 1))
                    .stream().findFirst().map(NursingHandover::getHandedOverAt).orElse(null);
            TaskCounts t = null;
            if (counts != null) {
                long due = 0, overdue = 0, upcoming = 0, inf = 0;
                for (Admission a : inWard) {
                    TaskCounts c = counts.get(a.getId());
                    if (c != null) {
                        due += c.dueNow();
                        overdue += c.overdue();
                        upcoming += c.upcoming();
                        inf += c.activeInfusions();
                    }
                }
                t = new TaskCounts(due, overdue, upcoming, inf);
            }
            rows.add(new WardStaffing(w.getId(), w.getName(), inWard.size(), here, status, waiting, last, t));
        }
        if (counts == null) {
            warnings.add("Task counts are unavailable right now (treatment service could not be reached).");
        }
        return new StaffingOverview(when, rows, wide, warnings);
    }

    private Map<UUID, TaskCounts> taskCounts(Scope scope, List<UUID> admissionIds) {
        if (admissionIds.isEmpty()) {
            return Map.of();
        }
        try {
            ApiResponse<Map<UUID, TaskCounts>> r = client.post("treatment-service", "/api/v1/treatments/internal/nursing/task-counts",
                    scope.tenantId(), scope.hospitalId(), null, Map.of("admissionIds", admissionIds),
                    new ParameterizedTypeReference<ApiResponse<Map<UUID, TaskCounts>>>() { });
            return r == null || r.data() == null ? Map.of() : r.data();
        } catch (RuntimeException e) {
            log.warn("Nursing task counts unavailable: {}", e.getMessage());
            return null;
        }
    }

    private static OnDuty duty(NursingCoverage c) {
        return new OnDuty(c.getStaffId(), c.getStaffName(), c.getCoverageRole(), c.getShiftName(), c.getEndsAt(), c.isHospitalWide());
    }

    // ================================================================== handover

    @Transactional
    public HandoverView handOver(HandoverRequest r) {
        Scope scope = scopes.hospitalScope();
        Ward w = wards.findByIdAndTenantIdAndHospitalId(r.wardId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Ward"));
        requireWard(scope, w);
        List<Admission> inWard = admissions.inWards(scope.tenantId(), scope.hospitalId(), List.of(w.getId()), ACTIVE);
        Map<UUID, Admission> byId = inWard.stream().collect(Collectors.toMap(Admission::getId, a -> a));
        NursingHandover h = new NursingHandover();
        h.setTenantId(scope.tenantId());
        h.setHospitalId(scope.hospitalId());
        h.setWard(w);
        h.setShiftName(blank(r.shiftName()));
        h.setHandedOverBy(scope.actor().auditId());
        h.setHandedOverByName(ActorResolver.currentDisplayName());
        h.setHandedOverAt(now());
        h.setSummary(blank(r.summary()));
        h.setPatientsCount(inWard.size());
        Set<UUID> seen = new java.util.HashSet<>();
        for (HandoverNoteRequest n : r.notes() == null ? List.<HandoverNoteRequest>of() : r.notes()) {
            Admission a = byId.get(n.admissionId());
            if (a == null) {
                throw new BusinessRuleException("PATIENT_NOT_IN_WARD", "A handover note refers to a patient who is not in " + w.getName() + ".");
            }
            if (!seen.add(a.getId())) {
                throw new BusinessRuleException("DUPLICATE_HANDOVER_NOTE", "Write one note per patient.");
            }
            NursingHandoverNote note = new NursingHandoverNote();
            note.setHandover(h);
            note.setAdmission(a);
            note.setNote(n.note().trim());
            h.getNotes().add(note);
        }
        handovers.save(h);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "NURSING_HANDOVER_SUBMITTED", "NursingHandover",
                h.getId(), null, w.getName() + " · " + inWard.size() + " patient(s)");
        return handoverView(h);
    }

    @Transactional
    public HandoverView acknowledge(UUID handoverId, AcknowledgeRequest r) {
        Scope scope = scopes.hospitalScope();
        NursingHandover h = handovers.findByIdAndTenantIdAndHospitalId(handoverId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Handover"));
        requireWard(scope, h.getWard());
        if (h.getStatus() == HandoverStatus.ACKNOWLEDGED) {
            throw new InvalidStateTransitionException("HANDOVER_ACKNOWLEDGED", "This handover was already acknowledged by "
                    + h.getAcknowledgedByName() + ".");
        }
        if (h.getHandedOverBy().equals(scope.actor().auditId())) {
            throw new BusinessRuleException("OWN_HANDOVER", "The incoming nurse acknowledges the handover, not the person who wrote it.");
        }
        h.setStatus(HandoverStatus.ACKNOWLEDGED);
        h.setAcknowledgedBy(scope.actor().auditId());
        h.setAcknowledgedByName(ActorResolver.currentDisplayName());
        h.setAcknowledgedAt(now());
        h.setAcknowledgementNote(r == null ? null : blank(r.note()));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "NURSING_HANDOVER_ACKNOWLEDGED", "NursingHandover",
                h.getId(), null, h.getWard().getName());
        return handoverView(h);
    }

    @Transactional(readOnly = true)
    public List<HandoverView> handovers(UUID wardId, int days) {
        Scope scope = scopes.hospitalScope();
        Collection<UUID> wardIds;
        if (wardId != null) {
            Ward w = wards.findByIdAndTenantIdAndHospitalId(wardId, scope.tenantId(), scope.hospitalId())
                    .orElseThrow(() -> new ResourceNotFoundException("Ward"));
            requireWardRead(scope, w);
            wardIds = List.of(w.getId());
        } else {
            Coverage c = myCoverage(scope);
            boolean all = c.hospitalWide() || scope.actor().has(COVERAGE_MANAGE);
            wardIds = all ? wardNames(scope).keySet() : c.wardIds();
        }
        if (wardIds.isEmpty()) {
            return List.of();
        }
        return handovers.findByTenantIdAndHospitalIdAndWard_IdInAndHandedOverAtAfterOrderByHandedOverAtDesc(scope.tenantId(),
                        scope.hospitalId(), wardIds, now().minus(Duration.ofDays(Math.max(1, Math.min(days, 31)))), PageRequest.of(0, 100))
                .stream().map(this::handoverView).toList();
    }

    private void requireWard(Scope scope, Ward w) {
        if (!scope.actor().has(EXEMPT) && !myCoverage(scope).covers(w.getId())) {
            throw notCovering(w);
        }
    }

    /** Reading a ward's handovers: coverage of the ward, or roster management (no patient care rights implied). */
    private void requireWardRead(Scope scope, Ward w) {
        if (scope.actor().has(COVERAGE_MANAGE) || scope.actor().has(EXEMPT)) {
            return;
        }
        requireWard(scope, w);
    }

    private HandoverView handoverView(NursingHandover h) {
        List<HandoverNoteView> notes = h.getNotes().stream().map(n -> new HandoverNoteView(n.getAdmission().getId(),
                n.getAdmission().getPatientName(), n.getAdmission().getPatientUhid(),
                n.getAdmission().getCurrentBed() == null ? null : n.getAdmission().getCurrentBed().getBedNumber(), n.getNote())).toList();
        return new HandoverView(h.getId(), h.getWard().getId(), h.getWard().getName(), h.getShiftName(), h.getHandedOverBy(),
                h.getHandedOverByName(), h.getHandedOverAt(), h.getSummary(), h.getPatientsCount(), h.getStatus(),
                h.getAcknowledgedByName(), h.getAcknowledgedAt(), h.getAcknowledgementNote(), notes);
    }

    // ================================================================== helpers

    Map<UUID, String> wardNames(Scope scope) {
        Map<UUID, String> m = new LinkedHashMap<>();
        wards.findByTenantIdAndHospitalIdAndStatusOrderByNameAsc(scope.tenantId(), scope.hospitalId(), WardStatus.ACTIVE)
                .forEach(w -> m.put(w.getId(), w.getName()));
        return m;
    }

    private static CoverageView view(NursingCoverage c, Map<UUID, String> names, Instant now) {
        String state = c.getCancelledAt() != null ? "CANCELLED" : c.activeAt(now) ? "ON_DUTY"
                : c.getStartsAt().isAfter(now) ? "UPCOMING" : "ENDED";
        Map<UUID, String> n = new HashMap<>(names);
        return new CoverageView(c.getId(), c.getStaffId(), c.getStaffName(), c.getCoverageRole(), c.getCoverageType(), c.isHospitalWide(),
                c.getWardIds().stream().map(id -> new WardRef(id, n.getOrDefault(id, "Ward (inactive)"))).toList(),
                c.getShiftName(), c.getStartsAt(), c.getEndsAt(), c.getSubstitutesForName(), c.getSupervisorName(), c.getNotes(),
                state, c.getCancelledAt(), c.getCancelReason());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

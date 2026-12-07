package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.CareTeamMember;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.repository.AdmissionRepository;
import com.tattvamedha.moms.admission.repository.CareTeamRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 25: the care team of an admission. Membership is what lets a doctor document, order and prescribe for an
 * inpatient (treatment-service asks {@link #access}); being a doctor of the same hospital is not enough.
 *
 * <ul>
 *   <li>ATTENDING: the admission's attending doctor; replaced (old row ended) when the attending doctor changes.</li>
 *   <li>ADMITTING: the admitting doctor, for a limited time after admission when different from the attending.</li>
 *   <li>CONSULTANT: added when a specialist accepts a referral; ends (after a follow-up window) when it completes.</li>
 *   <li>COVERING: a named doctor covering for a stated period (night duty, leave).</li>
 *   <li>EMERGENCY: emergency access by any doctor with a reason; short and always audited.</li>
 * </ul>
 * Everything ends when the admission is discharged or cancelled.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CareTeamService {

    public static final String MANAGE = "admission.careteam.manage";
    public static final String EMERGENCY = "admission.careteam.emergency";
    /** Supervisors (medical superintendent) may act on any admission; kept from the encounter rules. */
    public static final String OVERRIDE = "treatment.encounter.override";
    private static final String DOCTOR = "treatment.encounter.manage";
    private static final List<String> DOCTORS = List.of("DOCTOR");
    private static final Set<AdmissionStatus> ACTIVE = EnumSet.of(AdmissionStatus.ADMITTED, AdmissionStatus.DISCHARGE_INITIATED);

    private final CareTeamRepository team;
    private final AdmissionRepository admissions;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Value("${moms.admission.care-team.admitting-hours:48}")
    private long admittingHours = 48;
    @Value("${moms.admission.care-team.emergency-hours:4}")
    private long emergencyHours = 4;
    @Value("${moms.admission.care-team.covering-max-hours:168}")
    private long coveringMaxHours = 168;

    // ------------------------------------------------------------------ records

    public record Member(UUID id, UUID staffId, String staffName, UUID departmentId, String departmentName, String role,
                         String sourceType, UUID sourceId, String reason, Instant startedAt, Instant expiresAt, Instant endedAt,
                         String endedByName, String endReason, String addedByName, boolean active) {
    }

    public record CareTeam(UUID admissionId, String admissionStatus, UUID attendingDoctorId, List<Member> active,
                           List<Member> history, boolean canManage, boolean amMember) {
    }

    /** Internal answer for treatment-service: may this staff member act clinically on the admission now? */
    public record Access(UUID admissionId, UUID patientId, String admissionNumber, String admissionStatus, boolean admissionActive,
                         UUID attendingDoctorId, String attendingDoctorName, UUID departmentId, UUID wardId, String wardName,
                         String bedNumber, boolean member, List<String> roles) {
    }

    public record CoveringRequest(UUID staffId, Instant until, String reason) {
    }

    public record ConsultantRequest(UUID tenantId, UUID hospitalId, UUID referralId, UUID staffId, UUID departmentId,
                                    String departmentName, String reason) {
    }

    // ------------------------------------------------------------------ lifecycle hooks (called by AdmissionService)

    /** At admission: the attending doctor, and the admitting doctor for a limited time when someone else. */
    @Transactional
    public void seed(Scope scope, Admission a, String departmentName) {
        Instant at = a.getAdmittedAt();
        add(scope, a, a.getAttendingDoctorId(), a.getAttendingDoctorName(), a.getDepartmentId(), departmentName, "ATTENDING",
                "ADMISSION", null, "Attending doctor at admission", at, null);
        if (a.getAdmittingDoctorId() != null && !a.getAdmittingDoctorId().equals(a.getAttendingDoctorId())) {
            add(scope, a, a.getAdmittingDoctorId(), a.getAdmittingDoctorName(), a.getDepartmentId(), departmentName, "ADMITTING",
                    "ADMISSION", null, "Admitting doctor", at, at.plus(Duration.ofHours(admittingHours)));
        }
    }

    /** The attending doctor changed (Edit details): the old responsibility ends, the new one starts; history kept. */
    @Transactional
    public void attendingChanged(Scope scope, Admission a, String departmentName, String reason) {
        Instant now = Instant.now();
        for (CareTeamMember m : team.open(scope.tenantId(), scope.hospitalId(), a.getId())) {
            if ("ATTENDING".equals(m.getRole())) {
                end(m, now, "Attending doctor changed: " + reason);
            }
        }
        team.flush();
        add(scope, a, a.getAttendingDoctorId(), a.getAttendingDoctorName(), a.getDepartmentId(), departmentName, "ATTENDING",
                "ATTENDING_CHANGE", null, reason, now, null);
    }

    /** Discharge completed or admission cancelled: every open membership ends. */
    @Transactional
    public void endAll(Scope scope, Admission a, String reason) {
        Instant now = Instant.now();
        for (CareTeamMember m : team.open(scope.tenantId(), scope.hospitalId(), a.getId())) {
            end(m, now, reason);
        }
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public CareTeam careTeam(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        Admission a = admission(scope, admissionId);
        Instant now = Instant.now();
        List<Member> all = team.findByTenantIdAndHospitalIdAndAdmissionIdOrderByStartedAtAsc(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().map(m -> view(m, now)).toList();
        List<Member> active = all.stream().filter(Member::active)
                .sorted(Comparator.comparingInt((Member m) -> roleOrder(m.role())).thenComparing(Member::startedAt)).toList();
        List<Member> history = all.stream().filter(m -> !m.active()).sorted(Comparator.comparing(Member::startedAt).reversed()).toList();
        UUID me = scope.actor().staffId();
        boolean amMember = me != null && active.stream().anyMatch(m -> me.equals(m.staffId()));
        return new CareTeam(a.getId(), a.getStatus().name(), a.getAttendingDoctorId(), active, history,
                ACTIVE.contains(a.getStatus()) && canManage(scope.actor(), a), amMember);
    }

    @Transactional(readOnly = true)
    public Access access(UUID tenantId, UUID hospitalId, UUID admissionId, UUID staffId) {
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, tenantId, hospitalId)
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        Instant now = Instant.now();
        boolean active = ACTIVE.contains(a.getStatus());
        List<String> roles = staffId == null ? List.of() : team.openFor(tenantId, hospitalId, admissionId, staffId).stream()
                .filter(m -> m.activeAt(now)).map(CareTeamMember::getRole).distinct().toList();
        return new Access(a.getId(), a.getPatientId(), a.getAdmissionNumber(), a.getStatus().name(), active, a.getAttendingDoctorId(),
                a.getAttendingDoctorName(), a.getDepartmentId(), a.getWard() == null ? null : a.getWard().getId(),
                a.getWard() == null ? null : a.getWard().getName(), a.getCurrentBed() == null ? null : a.getCurrentBed().getBedNumber(),
                active && !roles.isEmpty(), roles);
    }

    /** Roles of a staff member on an admission now (empty when not a member). */
    @Transactional(readOnly = true)
    public List<String> rolesOf(Scope scope, UUID admissionId, UUID staffId) {
        if (staffId == null) {
            return List.of();
        }
        Instant now = Instant.now();
        return team.openFor(scope.tenantId(), scope.hospitalId(), admissionId, staffId).stream()
                .filter(m -> m.activeAt(now)).map(CareTeamMember::getRole).sorted(Comparator.comparingInt(CareTeamService::roleOrder))
                .distinct().toList();
    }

    /** The admissions on which a doctor is currently on the care team (their inpatient list). */
    @Transactional(readOnly = true)
    public List<UUID> myAdmissions(Scope scope) {
        UUID me = scope.actor().staffId();
        if (me == null) {
            return List.of();
        }
        Instant now = Instant.now();
        return team.openForStaff(scope.tenantId(), scope.hospitalId(), me).stream().filter(m -> m.activeAt(now))
                .map(CareTeamMember::getAdmissionId).distinct().toList();
    }

    /** Throws unless the doctor is on the admission's care team now (or the actor holds the supervisor override). */
    public void requireMember(Scope scope, Admission a, UUID doctorId, boolean self) {
        if (self && scope.actor().has(OVERRIDE)) {
            return;
        }
        if (rolesOf(scope, a.getId(), doctorId).isEmpty()) {
            throw new ScopeViolationException("NOT_ON_CARE_TEAM", self
                    ? "You are not on this patient's care team. Ask the attending doctor for a consultation request or covering access, or use emergency access with a reason."
                    : "The selected doctor is not on this patient's care team.");
        }
    }

    // ------------------------------------------------------------------ actions

    /** A doctor covers the patient for a stated period. Added by the attending doctor or a care-team manager. */
    @Transactional
    public CareTeam addCovering(UUID admissionId, CoveringRequest r) {
        Scope scope = scopes.hospitalScope();
        Admission a = activeAdmission(scope, admissionId);
        requireManage(scope, a);
        if (r.staffId() == null || r.until() == null || blank(r.reason())) {
            throw new BusinessRuleException("COVERING_DETAILS_REQUIRED", "Choose the doctor, until when they cover, and the reason.");
        }
        Instant now = Instant.now();
        if (!r.until().isAfter(now) || r.until().isAfter(now.plus(Duration.ofHours(coveringMaxHours)))) {
            throw new BusinessRuleException("COVERING_PERIOD_INVALID",
                    "Covering must end in the future and within " + coveringMaxHours + " hours.");
        }
        var doctor = references.clinician(scope, r.staffId(), null, DOCTORS);
        UUID dept = memberDepartment(a, doctor);
        add(scope, a, doctor.staffId(), doctor.displayName(), dept, departmentName(scope, dept), "COVERING", "COVERAGE", null, r.reason().trim(),
                now, r.until());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CARE_TEAM_COVERING_ADDED", "Admission",
                a.getId(), a.getPatientId(), "until " + r.until());
        return careTeam(admissionId);
    }

    /** Emergency access: any doctor, with a reason, for a short fixed time. Audited as sensitive access. */
    @Transactional
    public CareTeam emergencyAccess(UUID admissionId, String reason) {
        Scope scope = scopes.hospitalScope();
        Admission a = activeAdmission(scope, admissionId);
        UUID me = scope.actor().staffId();
        if (me == null || !scope.actor().has(EMERGENCY)) {
            throw new ScopeViolationException("EMERGENCY_ACCESS_NOT_ALLOWED", "Emergency access is for doctors only.");
        }
        if (blank(reason) || reason.trim().length() < 10) {
            throw new BusinessRuleException("EMERGENCY_REASON_REQUIRED", "Describe the emergency (at least 10 characters).");
        }
        Instant now = Instant.now();
        var doctor = references.clinician(scope, me, null, DOCTORS);
        UUID dept = memberDepartment(a, doctor);
        add(scope, a, me, doctor.displayName(), dept, departmentName(scope, dept), "EMERGENCY", "EMERGENCY_ACCESS", null, reason.trim(), now,
                now.plus(Duration.ofHours(emergencyHours)));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "CARE_TEAM_EMERGENCY_ACCESS", "Admission",
                a.getId(), a.getPatientId(), "for " + emergencyHours + " h");
        return careTeam(admissionId);
    }

    /** Ends a membership (not the attending doctor's: change the attending doctor in Edit details). */
    @Transactional
    public CareTeam endMember(UUID admissionId, UUID memberId, String reason) {
        Scope scope = scopes.hospitalScope();
        Admission a = admission(scope, admissionId);
        CareTeamMember m = team.findByIdAndTenantIdAndHospitalId(memberId, scope.tenantId(), scope.hospitalId())
                .filter(x -> x.getAdmissionId().equals(admissionId)).orElseThrow(() -> new ResourceNotFoundException("Care team member"));
        if (m.getEndedAt() != null) {
            throw new InvalidStateTransitionException("MEMBERSHIP_ALREADY_ENDED", "This membership has already ended.");
        }
        if ("ATTENDING".equals(m.getRole())) {
            throw new BusinessRuleException("ATTENDING_CANNOT_BE_REMOVED",
                    "Change the attending doctor with Edit details; the admission always has one.");
        }
        UUID me = scope.actor().staffId();
        boolean own = me != null && me.equals(m.getStaffId());
        if (!own) {
            requireManage(scope, a);
        }
        if (blank(reason)) {
            throw new BusinessRuleException("REASON_REQUIRED", "Give a reason.");
        }
        end(m, Instant.now(), reason.trim());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CARE_TEAM_MEMBER_ENDED", "Admission",
                a.getId(), a.getPatientId(), m.getRole());
        return careTeam(admissionId);
    }

    /** Internal (treatment-service, referral accepted): the specialist joins as consultant. Idempotent per referral. */
    @Transactional
    public Member addConsultant(UUID admissionId, ConsultantRequest r) {
        Admission a = admissions.findByIdAndTenantIdAndHospitalId(admissionId, r.tenantId(), r.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
        var existing = team.findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndSourceId(r.tenantId(), r.hospitalId(), admissionId,
                "REFERRAL", r.referralId());
        if (existing.isPresent()) {
            return view(existing.get(), Instant.now());
        }
        if (!ACTIVE.contains(a.getStatus())) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
        }
        Scope scope = new Scope(r.tenantId(), r.hospitalId(), ActorResolver.current());
        var doctor = references.clinician(scope, r.staffId(), r.departmentId(), DOCTORS);
        CareTeamMember m = add(scope, a, doctor.staffId(), doctor.displayName(), r.departmentId(), r.departmentName(), "CONSULTANT",
                "REFERRAL", r.referralId(), r.reason(), Instant.now(), null);
        return view(m, Instant.now());
    }

    /**
     * Internal: the referral was completed, declined, cancelled or reassigned. The consultant keeps access for the
     * follow-up window (0 = ends now), so they can review results they ordered; then it expires by itself.
     */
    @Transactional
    public void consultantDone(UUID tenantId, UUID hospitalId, UUID admissionId, UUID referralId, long followUpHours, String reason) {
        team.findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndSourceId(tenantId, hospitalId, admissionId, "REFERRAL", referralId)
                .filter(m -> m.getEndedAt() == null)
                .ifPresent(m -> {
                    Instant now = Instant.now();
                    if (followUpHours <= 0) {
                        end(m, now, reason);
                    } else {
                        Instant until = now.plus(Duration.ofHours(followUpHours));
                        if (m.getExpiresAt() == null || m.getExpiresAt().isAfter(until)) {
                            m.setExpiresAt(until);
                            m.setEndReason(reason + " (follow-up access until " + until + ")");
                        }
                    }
                });
    }

    // ------------------------------------------------------------------ helpers

    /** The doctor's department for the care-team list: the admission's department when they belong to it, else their first. */
    private static UUID memberDepartment(Admission a, com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef doctor) {
        List<UUID> depts = doctor.departmentIds() == null ? List.of() : doctor.departmentIds();
        if (a.getDepartmentId() != null && depts.contains(a.getDepartmentId())) {
            return a.getDepartmentId();
        }
        return depts.isEmpty() ? null : depts.get(0);
    }

    /** Display name only; a lookup failure leaves it empty rather than blocking the care-team change. */
    private String departmentName(Scope scope, UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        try {
            return references.activeDepartment(scope, departmentId).name();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean canManage(CurrentActor actor, Admission a) {
        return actor.has(MANAGE) || (actor.staffId() != null && actor.staffId().equals(a.getAttendingDoctorId()) && actor.has(DOCTOR));
    }

    private void requireManage(Scope scope, Admission a) {
        if (!canManage(scope.actor(), a)) {
            throw new ScopeViolationException("CARE_TEAM_MANAGE_NOT_ALLOWED",
                    "Only the attending doctor or a care-team manager can change the care team.");
        }
    }

    private CareTeamMember add(Scope scope, Admission a, UUID staffId, String staffName, UUID departmentId, String departmentName,
                               String role, String sourceType, UUID sourceId, String reason, Instant start, Instant expires) {
        CareTeamMember m = new CareTeamMember();
        m.setTenantId(scope.tenantId());
        m.setHospitalId(scope.hospitalId());
        m.setAdmissionId(a.getId());
        m.setPatientId(a.getPatientId());
        m.setStaffId(staffId);
        m.setStaffName(staffName);
        m.setDepartmentId(departmentId);
        m.setDepartmentName(departmentName);
        m.setRole(role);
        m.setSourceType(sourceType);
        m.setSourceId(sourceId);
        m.setReason(reason == null ? null : reason.length() > 500 ? reason.substring(0, 500) : reason);
        m.setStartedAt(start);
        m.setExpiresAt(expires);
        UUID by = scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId();
        m.setAddedBy(by);
        m.setAddedByName(scope.actor().serviceAccount() ? "System" : ActorResolver.currentDisplayName());
        team.saveAndFlush(m);
        log.info("Care team member added admissionId={} role={} source={}", a.getId(), role, sourceType);
        return m;
    }

    private static void end(CareTeamMember m, Instant at, String reason) {
        m.setEndedAt(at.isBefore(m.getStartedAt()) ? m.getStartedAt() : at);
        m.setEndReason(reason == null ? null : reason.length() > 500 ? reason.substring(0, 500) : reason);
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        if (actor != null && !actor.serviceAccount()) {
            m.setEndedBy(actor.staffId() != null ? actor.staffId() : actor.userId());
            m.setEndedByName(ActorResolver.currentDisplayName());
        }
    }

    private static Member view(CareTeamMember m, Instant now) {
        return new Member(m.getId(), m.getStaffId(), m.getStaffName(), m.getDepartmentId(), m.getDepartmentName(), m.getRole(),
                m.getSourceType(), m.getSourceId(), m.getReason(), m.getStartedAt(), m.getExpiresAt(),
                m.getEndedAt() != null ? m.getEndedAt() : (m.getExpiresAt() != null && !m.getExpiresAt().isAfter(now) ? m.getExpiresAt() : null),
                m.getEndedByName(), m.getEndedAt() == null && m.getExpiresAt() != null && !m.getExpiresAt().isAfter(now) ? "Access expired" : m.getEndReason(),
                m.getAddedByName(), m.activeAt(now));
    }

    static int roleOrder(String role) {
        return switch (role) {
            case "ATTENDING" -> 0;
            case "ADMITTING" -> 1;
            case "CONSULTANT" -> 2;
            case "COVERING" -> 3;
            default -> 4;
        };
    }

    private Admission admission(Scope scope, UUID id) {
        return admissions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Admission"));
    }

    private Admission activeAdmission(Scope scope, UUID id) {
        Admission a = admission(scope, id);
        if (!ACTIVE.contains(a.getStatus())) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
        }
        return a;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

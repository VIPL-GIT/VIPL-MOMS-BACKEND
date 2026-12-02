package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.CareTeamClient.Access;
import com.tattvamedha.moms.treatment.entity.AdmissionProblem;
import com.tattvamedha.moms.treatment.repository.AdmissionProblemRepository;
import com.tattvamedha.moms.treatment.repository.DiagnosisRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 25: the problem list of an admission. Each doctor of the care team adds the conditions they diagnose; one
 * active problem is the primary reason for admission. Nothing is overwritten: classification and status changes are
 * events, and a change based on an outdated view is refused (version check), so two doctors never silently replace
 * each other's entries.
 */
@Service
@RequiredArgsConstructor
public class AdmissionProblemService {

    public static final String MANAGE = "treatment.problem.manage";
    private static final Set<String> STATUSES = Set.of("ACTIVE", "RESOLVED", "RULED_OUT", "ENTERED_IN_ERROR");
    private static final Set<String> CERTAINTY = Set.of("PROVISIONAL", "CONFIRMED", "DIFFERENTIAL");
    private static final Set<String> SYSTEMS = Set.of("ICD-10", "SNOMED-CT", "LOCAL");

    private final AdmissionProblemRepository problems;
    private final DiagnosisRepository diagnoses;
    private final InpatientAccess access;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final JdbcTemplate jdbc;

    public record ProblemRequest(String code, String codingSystem, String description, String classification, String certainty,
                                 LocalDate onsetDate, UUID responsibleDepartmentId, String notes, UUID diagnosisId,
                                 UUID longitudinalProblemId, Boolean replacePrimary) {
    }

    public record StatusRequest(String status, String reason, Long version) {
    }

    public record ClassificationRequest(String classification, String reason, Long version) {
    }

    public record ProblemView(UUID id, UUID admissionId, UUID encounterId, UUID diagnosisId, UUID longitudinalProblemId, String code,
                              String codingSystem, String description, String classification, String certainty, String status,
                              LocalDate onsetDate, Instant recordedAt, UUID recordedBy, String recordedByName,
                              UUID responsibleDepartmentId, String responsibleDepartmentName, String notes, Instant statusChangedAt,
                              String statusChangedByName, String statusReason, long version) {
    }

    public record ProblemEvent(UUID problemId, String event, String oldValue, String newValue, String reason, String actorName,
                               Instant occurredAt) {
    }

    @Transactional(readOnly = true)
    public List<ProblemView> list(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        access.requireRead(scope, admissionId);
        return problems.findByTenantIdAndHospitalIdAndAdmissionIdOrderByRecordedAtAsc(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().sorted((a, b) -> rank(a) - rank(b)).map(AdmissionProblemService::view).toList();
    }

    /** For the discharge summary (internal): every problem of the admission, including resolved ones. */
    @Transactional(readOnly = true)
    public List<ProblemView> all(Scope scope, UUID admissionId) {
        return problems.findByTenantIdAndHospitalIdAndAdmissionIdOrderByRecordedAtAsc(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().sorted((a, b) -> rank(a) - rank(b)).map(AdmissionProblemService::view).toList();
    }

    @Transactional(readOnly = true)
    public List<ProblemEvent> history(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        access.requireRead(scope, admissionId);
        return jdbc.query("""
                SELECT problem_id, event, old_value, new_value, reason, actor_name, occurred_at FROM admission_problem_events
                WHERE tenant_id = ? AND hospital_id = ? AND admission_id = ? ORDER BY occurred_at DESC""",
                (rs, i) -> new ProblemEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getTimestamp(7).toInstant()), scope.tenantId(), scope.hospitalId(), admissionId);
    }

    @Transactional
    public ProblemView add(UUID admissionId, ProblemRequest r) {
        Scope scope = scopes.hospitalScope();
        requireManage(scope);
        Access a = access.requireWrite(scope, admissionId);
        if (r == null || blank(r.description())) {
            throw new BusinessRuleException("PROBLEM_DESCRIPTION_REQUIRED", "Describe the condition.");
        }
        String classification = r.classification() == null ? "SECONDARY" : r.classification();
        if (!"PRIMARY".equals(classification) && !"SECONDARY".equals(classification)) {
            throw new BusinessRuleException("PROBLEM_CLASSIFICATION_INVALID", "Choose primary or secondary.");
        }
        String certainty = r.certainty() == null ? "PROVISIONAL" : r.certainty();
        if (!CERTAINTY.contains(certainty)) {
            throw new BusinessRuleException("PROBLEM_CERTAINTY_INVALID", "Choose provisional, confirmed or differential.");
        }
        String code = blank(r.code()) ? null : r.code().trim().toUpperCase();
        String system = code == null ? null : (r.codingSystem() == null ? "ICD-10" : r.codingSystem());
        if (system != null && !SYSTEMS.contains(system)) {
            throw new BusinessRuleException("PROBLEM_CODING_SYSTEM_INVALID", "Use ICD-10, SNOMED-CT or a local code.");
        }
        if (r.onsetDate() != null && r.onsetDate().isAfter(LocalDate.now())) {
            throw new BusinessRuleException("PROBLEM_ONSET_IN_FUTURE", "Onset cannot be in the future.");
        }
        if (r.diagnosisId() != null) {
            diagnoses.findById(r.diagnosisId())
                    .filter(d -> d.getTenantId().equals(scope.tenantId()) && d.getHospitalId().equals(scope.hospitalId())
                            && d.getPatientId().equals(a.patientId()))
                    .orElseThrow(() -> new BusinessRuleException("DIAGNOSIS_NOT_FOR_PATIENT", "That diagnosis is not this patient's."));
        }
        // Serialise primary changes per admission.
        jdbc.queryForObject("SELECT CAST(pg_advisory_xact_lock(hashtext(?)) AS text)", String.class, "problems:" + admissionId);
        if ("PRIMARY".equals(classification)) {
            var current = problems.activePrimary(scope.tenantId(), scope.hospitalId(), admissionId);
            if (current.isPresent()) {
                if (!Boolean.TRUE.equals(r.replacePrimary())) {
                    throw new DuplicateResourceException("PRIMARY_PROBLEM_EXISTS", "'" + current.get().getDescription()
                            + "' is already the primary problem. Add this as secondary, or confirm that it replaces the primary.");
                }
                AdmissionProblem old = current.get();
                old.setClassification("SECONDARY");
                problems.saveAndFlush(old);
                event(scope, old, "CLASSIFICATION_CHANGED", "PRIMARY", "SECONDARY", "Replaced as primary by: " + r.description().trim());
            }
        }
        String departmentName = null;
        if (r.responsibleDepartmentId() != null) {
            var dept = references.activeDepartment(scope, r.responsibleDepartmentId());
            departmentName = dept == null ? null : dept.name();
        }
        AdmissionProblem p = new AdmissionProblem();
        p.setTenantId(scope.tenantId());
        p.setHospitalId(scope.hospitalId());
        p.setPatientId(a.patientId());
        p.setAdmissionId(admissionId);
        p.setEncounterId(myEncounter(scope, admissionId));
        p.setDiagnosisId(r.diagnosisId());
        p.setLongitudinalProblemId(r.longitudinalProblemId());
        p.setCode(code);
        p.setCodingSystem(system);
        p.setDescription(r.description().trim());
        p.setClassification(classification);
        p.setCertainty(certainty);
        p.setStatus("ACTIVE");
        p.setOnsetDate(r.onsetDate());
        p.setRecordedAt(Instant.now());
        p.setRecordedBy(scope.actor().staffId());
        p.setRecordedByName(ActorResolver.currentDisplayName());
        p.setResponsibleDepartmentId(r.responsibleDepartmentId());
        p.setResponsibleDepartmentName(departmentName);
        p.setNotes(blank(r.notes()) ? null : r.notes().trim());
        problems.saveAndFlush(p);
        event(scope, p, "ADDED", null, classification + " " + certainty, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ADMISSION_PROBLEM_ADDED", "Admission",
                admissionId, a.patientId(), code);
        return view(p);
    }

    @Transactional
    public ProblemView changeStatus(UUID admissionId, UUID problemId, StatusRequest r) {
        Scope scope = scopes.hospitalScope();
        requireManage(scope);
        access.requireWrite(scope, admissionId);
        AdmissionProblem p = problem(scope, admissionId, problemId);
        if (r == null || r.status() == null || !STATUSES.contains(r.status())) {
            throw new BusinessRuleException("PROBLEM_STATUS_INVALID", "Choose active, resolved, ruled out or entered in error.");
        }
        checkVersion(p, r.version());
        if (r.status().equals(p.getStatus())) {
            throw new InvalidStateTransitionException("PROBLEM_STATUS_UNCHANGED", "The problem already has that status.");
        }
        if ("ENTERED_IN_ERROR".equals(p.getStatus())) {
            throw new InvalidStateTransitionException("PROBLEM_ENTERED_IN_ERROR", "A problem entered in error cannot be changed.");
        }
        if (!"ACTIVE".equals(r.status()) && blank(r.reason())) {
            throw new BusinessRuleException("REASON_REQUIRED", "Give a reason.");
        }
        if ("ACTIVE".equals(r.status()) && "PRIMARY".equals(p.getClassification())
                && problems.activePrimary(scope.tenantId(), scope.hospitalId(), admissionId).isPresent()) {
            p.setClassification("SECONDARY"); // re-activated beside a newer primary
        }
        String old = p.getStatus();
        p.setStatus(r.status());
        p.setStatusChangedAt(Instant.now());
        p.setStatusChangedBy(scope.actor().staffId());
        p.setStatusChangedByName(ActorResolver.currentDisplayName());
        p.setStatusReason(blank(r.reason()) ? null : r.reason().trim());
        problems.saveAndFlush(p);
        event(scope, p, "STATUS_CHANGED", old, r.status(), p.getStatusReason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "ADMISSION_PROBLEM_" + r.status(), "Admission",
                admissionId, p.getPatientId(), p.getCode());
        return view(p);
    }

    @Transactional
    public ProblemView changeClassification(UUID admissionId, UUID problemId, ClassificationRequest r) {
        Scope scope = scopes.hospitalScope();
        requireManage(scope);
        access.requireWrite(scope, admissionId);
        AdmissionProblem p = problem(scope, admissionId, problemId);
        if (r == null || !("PRIMARY".equals(r.classification()) || "SECONDARY".equals(r.classification()))) {
            throw new BusinessRuleException("PROBLEM_CLASSIFICATION_INVALID", "Choose primary or secondary.");
        }
        checkVersion(p, r.version());
        if (!"ACTIVE".equals(p.getStatus())) {
            throw new InvalidStateTransitionException("PROBLEM_NOT_ACTIVE", "Only an active problem can be made primary or secondary.");
        }
        if (r.classification().equals(p.getClassification())) {
            throw new InvalidStateTransitionException("PROBLEM_CLASSIFICATION_UNCHANGED", "Nothing changed.");
        }
        jdbc.queryForObject("SELECT CAST(pg_advisory_xact_lock(hashtext(?)) AS text)", String.class, "problems:" + admissionId);
        if ("PRIMARY".equals(r.classification())) {
            problems.activePrimary(scope.tenantId(), scope.hospitalId(), admissionId).ifPresent(old -> {
                old.setClassification("SECONDARY");
                problems.saveAndFlush(old);
                event(scope, old, "CLASSIFICATION_CHANGED", "PRIMARY", "SECONDARY", "Replaced as primary by: " + p.getDescription());
            });
        }
        String old = p.getClassification();
        p.setClassification(r.classification());
        problems.saveAndFlush(p);
        event(scope, p, "CLASSIFICATION_CHANGED", old, r.classification(), blank(r.reason()) ? null : r.reason().trim());
        return view(p);
    }

    // ------------------------------------------------------------------ helpers

    private UUID myEncounter(Scope scope, UUID admissionId) {
        if (scope.actor().staffId() == null) {
            return null;
        }
        List<UUID> ids = jdbc.queryForList("""
                SELECT id FROM encounters WHERE tenant_id = ? AND hospital_id = ? AND admission_id = ? AND doctor_id = ?
                  AND status <> 'CANCELLED' ORDER BY started_at DESC LIMIT 1""", UUID.class,
                scope.tenantId(), scope.hospitalId(), admissionId, scope.actor().staffId());
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void event(Scope scope, AdmissionProblem p, String event, String oldValue, String newValue, String reason) {
        jdbc.update("""
                INSERT INTO admission_problem_events (id, tenant_id, hospital_id, problem_id, admission_id, event, old_value, new_value,
                                                      reason, actor_id, actor_name, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())""", UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), p.getId(),
                p.getAdmissionId(), event, oldValue, newValue, reason,
                scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId(), ActorResolver.currentDisplayName());
    }

    private AdmissionProblem problem(Scope scope, UUID admissionId, UUID problemId) {
        return problems.findByIdAndTenantIdAndHospitalId(problemId, scope.tenantId(), scope.hospitalId())
                .filter(p -> p.getAdmissionId().equals(admissionId))
                .orElseThrow(() -> new ResourceNotFoundException("Problem"));
    }

    private static void checkVersion(AdmissionProblem p, Long version) {
        if (version != null && version != p.getVersion()) {
            throw new InvalidStateTransitionException("PROBLEM_CHANGED_MEANWHILE",
                    "Another doctor changed this problem a moment ago. Reload the list and check before changing it.");
        }
    }

    private static void requireManage(Scope scope) {
        if (!scope.actor().has(MANAGE) && !scope.actor().has(InpatientAccess.OVERRIDE)) {
            throw new ScopeViolationException("ACCESS_DENIED", "You cannot change the problem list.");
        }
    }

    private static int rank(AdmissionProblem p) {
        int s = switch (p.getStatus()) {
            case "ACTIVE" -> 0;
            case "RESOLVED" -> 20;
            case "RULED_OUT" -> 30;
            default -> 40;
        };
        return s + ("PRIMARY".equals(p.getClassification()) ? 0 : 1);
    }

    static ProblemView view(AdmissionProblem p) {
        return new ProblemView(p.getId(), p.getAdmissionId(), p.getEncounterId(), p.getDiagnosisId(), p.getLongitudinalProblemId(),
                p.getCode(), p.getCodingSystem(), p.getDescription(), p.getClassification(), p.getCertainty(), p.getStatus(),
                p.getOnsetDate(), p.getRecordedAt(), p.getRecordedBy(), p.getRecordedByName(), p.getResponsibleDepartmentId(),
                p.getResponsibleDepartmentName(), p.getNotes(), p.getStatusChangedAt(), p.getStatusChangedByName(), p.getStatusReason(),
                p.getVersion());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}

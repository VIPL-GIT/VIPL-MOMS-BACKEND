package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.client.CareTeamClient.Access;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OpenEncounterRequest;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import com.tattvamedha.moms.treatment.service.EncounterService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IPD ward-round ordering. Every order and prescription belongs to an open inpatient encounter of the doctor who places
 * it, so each treating doctor (attending, admitting, consultant, covering, emergency access) orders under their own
 * name for the conditions they treat. This finds the signed-in doctor's own open inpatient encounter on the admission,
 * or opens one (no OPD appointment or OPD encounter is involved). Care-team membership is checked here and again by
 * the order and prescription rules; nothing the client sends about the patient, doctor or hospital is trusted.
 */
@Service
public class WardRoundOrdering {

    private static final Logger log = LoggerFactory.getLogger(WardRoundOrdering.class);
    private static final String OVERRIDE = "treatment.encounter.override";
    private static final List<String> CLINICIANS = List.of("DOCTOR", "THERAPIST", "PHYSIOTHERAPIST", "DIETITIAN", "COUNSELLOR");

    private final ScopeResolver scopes;
    private final InpatientAccess access;
    private final ConsultationPolicyService policies;
    private final ReferenceDataClient references;
    private final EncounterService encounters;
    private final JdbcTemplate jdbc;

    public WardRoundOrdering(ScopeResolver scopes, InpatientAccess access, ConsultationPolicyService policies, ReferenceDataClient references,
                             EncounterService encounters, JdbcTemplate jdbc) {
        this.scopes = scopes;
        this.access = access;
        this.policies = policies;
        this.references = references;
        this.encounters = encounters;
        this.jdbc = jdbc;
    }

    /**
     * {@code mayOrder}: the doctor can place orders and prescriptions on this admission now; otherwise {@code reason}
     * says why (not on the care team, admission closed, consultants only recommend here).
     */
    public record MyEncounter(UUID admissionId, UUID encounterId, String encounterNumber, boolean created, boolean mayOrder, String reason,
                              List<String> roles) {
    }

    @Transactional(readOnly = true)
    public MyEncounter find(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        Access a = access.access(scope, admissionId);
        Map<String, Object> mine = existing(scope, admissionId, actor.staffId());
        String reason = refusal(scope, actor, a);
        return new MyEncounter(admissionId, mine == null ? null : (UUID) mine.get("id"), mine == null ? null : (String) mine.get("encounter_number"),
                false, reason == null, reason, a.roles() == null ? List.of() : a.roles());
    }

    /** The doctor's own open inpatient encounter on the admission, opened now if there is none. */
    @Transactional
    public MyEncounter ensure(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        CurrentActor actor = scope.actor();
        if (actor.staffId() == null) {
            throw new ScopeViolationException("DOCTOR_REQUIRED", "Only a registered doctor can place inpatient orders.");
        }
        Access a = access.access(scope, admissionId);
        String reason = refusal(scope, actor, a);
        if (reason != null) {
            throw new ScopeViolationException("CANNOT_ORDER_ON_ADMISSION", reason);
        }
        // One encounter per doctor per admission, even when two tabs ask at the same moment.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "ipd-encounter:" + admissionId + ":" + actor.staffId());
        Map<String, Object> mine = existing(scope, admissionId, actor.staffId());
        if (mine != null) {
            return new MyEncounter(admissionId, (UUID) mine.get("id"), (String) mine.get("encounter_number"), false, true, null, a.roles());
        }
        ClinicianRef me = references.clinician(scope, actor.staffId(), null, CLINICIANS);
        UUID department = me.departmentIds() != null && me.departmentIds().contains(a.departmentId()) ? a.departmentId()
                : me.departmentIds() == null || me.departmentIds().isEmpty() ? null : me.departmentIds().get(0);
        if (department == null) {
            throw new BusinessRuleException("DOCTOR_HAS_NO_DEPARTMENT",
                    "Your staff record has no department at this hospital. Ask the administrator to assign one before ordering.");
        }
        var opened = encounters.open(new OpenEncounterRequest(a.patientId(), EncounterType.IPD, null, admissionId, department, actor.staffId(),
                "Inpatient care (" + (a.admissionNumber() == null ? "admission" : a.admissionNumber()) + ")"));
        log.info("Inpatient encounter opened for ward-round ordering admissionId={} doctor={} encounterId={}", admissionId, actor.staffId(), opened.id());
        return new MyEncounter(admissionId, opened.id(), opened.encounterNumber(), true, true, null, a.roles());
    }

    private Map<String, Object> existing(Scope scope, UUID admissionId, UUID staffId) {
        if (staffId == null) return null;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, encounter_number FROM encounters
                WHERE tenant_id = ? AND hospital_id = ? AND admission_id = ? AND doctor_id = ? AND status = 'IN_PROGRESS'
                ORDER BY started_at DESC LIMIT 1""", scope.tenantId(), scope.hospitalId(), admissionId, staffId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String refusal(Scope scope, CurrentActor actor, Access a) {
        if (!a.admissionActive()) {
            return "This admission is closed; orders can no longer be placed.";
        }
        if (actor.has(OVERRIDE)) {
            return null;
        }
        if (!a.member()) {
            return "You are not on this patient's care team. Ask the attending doctor for a consultation request or covering access, "
                    + "or use emergency access with a reason.";
        }
        if (policies.effective(scope.tenantId(), scope.hospitalId()).recommendOnly() && a.consultantOnly()) {
            return "In this hospital consultants recommend; the attending doctor places the orders. Add it to your recommendations.";
        }
        return null;
    }
}

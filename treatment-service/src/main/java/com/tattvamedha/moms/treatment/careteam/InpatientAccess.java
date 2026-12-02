package com.tattvamedha.moms.treatment.careteam;

import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.treatment.client.CareTeamClient;
import com.tattvamedha.moms.treatment.client.CareTeamClient.Access;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Phase 25: who may work on an inpatient. Belonging to the same hospital is not enough: clinical writes need active
 * care-team membership (attending, admitting, consultant, covering or emergency access). Admission-specific clinical
 * views are open to the care team, to nurses on duty for the patient's ward, and to supervisors.
 */
@Component
public class InpatientAccess {

    public static final String OVERRIDE = "treatment.encounter.override";
    public static final String CARE_TEAM_MANAGE = "admission.careteam.manage";
    private static final String ADMINISTER = "treatment.medication.administer";

    private final CareTeamClient careTeam;
    private final NursingAccessClient nursing;

    public InpatientAccess(CareTeamClient careTeam, NursingAccessClient nursing) {
        this.careTeam = careTeam;
        this.nursing = nursing;
    }

    /** The actor's care-team standing on the admission (no exception). */
    public Access access(Scope scope, UUID admissionId) {
        return careTeam.access(scope, admissionId, scope.actor().staffId());
    }

    /** Clinical write on an open admission: care-team member, or a supervisor holding the encounter override. */
    public Access requireWrite(Scope scope, UUID admissionId) {
        CurrentActor actor = scope.actor();
        Access a = access(scope, admissionId);
        if (!a.admissionActive()) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
        }
        if (actor.serviceAccount() || a.member() || actor.has(OVERRIDE)) {
            return a;
        }
        throw new ScopeViolationException("NOT_ON_CARE_TEAM",
                "You are not on this patient's care team. Ask the attending doctor for a consultation request or covering access, or use emergency access with a reason.");
    }

    /** The doctor of a new inpatient encounter must be on the care team (supervisors with the override excepted). */
    public Access requireDoctor(Scope scope, UUID admissionId, UUID doctorId) {
        Access a = careTeam.access(scope, admissionId, doctorId);
        if (!a.admissionActive()) {
            throw new InvalidStateTransitionException("ADMISSION_CLOSED", "This admission is closed.");
        }
        if (a.member() || scope.actor().serviceAccount() || scope.actor().has(OVERRIDE)) {
            return a;
        }
        throw new ScopeViolationException("NOT_ON_CARE_TEAM", "The doctor is not on this patient's care team.");
    }

    /** Admission-specific clinical views (problems, consultations, results to acknowledge). */
    public Access requireRead(Scope scope, UUID admissionId) {
        CurrentActor actor = scope.actor();
        Access a = access(scope, admissionId);
        if (actor.serviceAccount() || a.member() || actor.has(OVERRIDE) || actor.has(CARE_TEAM_MANAGE)) {
            return a;
        }
        if (actor.has(ADMINISTER) && a.admissionActive() && nursing.access(scope, admissionId).covered()) {
            return a;
        }
        throw new ScopeViolationException("NOT_ON_CARE_TEAM", "Only the patient's care team and the nurses on duty for the ward can open this.");
    }
}

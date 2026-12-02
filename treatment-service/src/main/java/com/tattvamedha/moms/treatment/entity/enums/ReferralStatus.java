package com.tattvamedha.moms.treatment.entity.enums;

/** Referral lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ReferralStatus {
    /** Requested; not yet accepted (shown as "Requested"). */
    OPEN,
    ACCEPTED,
    /** Phase 25: the specialist has started the inpatient consultation. */
    IN_CONSULTATION,
    /** Phase 25: accepted but postponed by the specialist, with a reason. */
    DEFERRED,
    COMPLETED,
    DECLINED,
    CANCELLED,
    /** Phase 25: closed without completion (for example the patient was discharged). */
    CLOSED
}

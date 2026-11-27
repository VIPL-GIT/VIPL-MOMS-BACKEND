package com.tattvamedha.moms.admission.entity.enums;

/** Five-level triage category. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum TriageLevel {
    RESUSCITATION,
    EMERGENT,
    URGENT,
    LESS_URGENT,
    NON_URGENT
}

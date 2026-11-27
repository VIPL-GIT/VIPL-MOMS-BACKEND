package com.tattvamedha.moms.admission.entity.enums;

/** Nursing observation. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ObservationType {
    VITALS,
    INTAKE_OUTPUT,
    MEDICATION_ADMINISTRATION,
    NURSING_NOTE,
    FALL_RISK,
    PAIN,
    WOUND_CARE
}

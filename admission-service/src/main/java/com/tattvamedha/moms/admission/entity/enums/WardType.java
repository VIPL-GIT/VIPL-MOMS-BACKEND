package com.tattvamedha.moms.admission.entity.enums;

/** Nursing unit type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum WardType {
    GENERAL,
    SEMI_PRIVATE,
    PRIVATE,
    ICU,
    NICU,
    PICU,
    HDU,
    EMERGENCY,
    MATERNITY,
    ISOLATION,
    DAYCARE
}

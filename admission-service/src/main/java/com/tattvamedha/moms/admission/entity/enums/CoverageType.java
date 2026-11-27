package com.tattvamedha.moms.admission.entity.enums;

/** Why the coverage exists. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum CoverageType {
    REGULAR,
    TEMPORARY,
    SUBSTITUTE,
    EMERGENCY,
    ON_CALL
}

package com.tattvamedha.moms.admission.entity.enums;

/** Bed readiness. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum HousekeepingStatus {
    READY,
    CLEANING,
    MAINTENANCE,
    BLOCKED
}

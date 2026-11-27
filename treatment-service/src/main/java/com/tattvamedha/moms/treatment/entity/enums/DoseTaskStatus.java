package com.tattvamedha.moms.treatment.entity.enums;

/** Scheduled dose state. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DoseTaskStatus {
    SCHEDULED,
    GIVEN,
    HELD,
    REFUSED,
    MISSED,
    CANCELLED
}

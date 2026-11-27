package com.tattvamedha.moms.pharmacy.entity.enums;

/** Batch status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum BatchStatus {
    ACTIVE,
    QUARANTINED,
    EXPIRED,
    EXHAUSTED
}

package com.tattvamedha.moms.billing.entity.enums;

/** Charge status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ChargeStatus {
    /** Posted but waiting for the department to confirm the service was performed (hospital policy). */
    PENDING,
    UNBILLED,
    BILLED,
    CANCELLED
}

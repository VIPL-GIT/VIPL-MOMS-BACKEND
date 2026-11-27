package com.tattvamedha.moms.billing.entity.enums;

/** Charge status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ChargeStatus {
    UNBILLED,
    BILLED,
    CANCELLED
}

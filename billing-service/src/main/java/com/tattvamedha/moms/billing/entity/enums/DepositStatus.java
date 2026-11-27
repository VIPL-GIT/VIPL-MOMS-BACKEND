package com.tattvamedha.moms.billing.entity.enums;

/** Advance deposit status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DepositStatus {
    ACTIVE,
    EXHAUSTED,
    REFUNDED
}

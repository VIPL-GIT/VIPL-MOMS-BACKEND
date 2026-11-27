package com.tattvamedha.moms.billing.entity.enums;

/** Payment status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PaymentStatus {
    COMPLETED,
    REVERSED
}

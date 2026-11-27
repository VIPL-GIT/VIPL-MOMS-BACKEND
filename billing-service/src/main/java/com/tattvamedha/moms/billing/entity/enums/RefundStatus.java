package com.tattvamedha.moms.billing.entity.enums;

/** Refund lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum RefundStatus {
    REQUESTED,
    APPROVED,
    PAID,
    REJECTED
}

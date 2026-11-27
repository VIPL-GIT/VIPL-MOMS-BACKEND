package com.tattvamedha.moms.billing.entity.enums;

/** Insurance claim lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ClaimStatus {
    DRAFT,
    SUBMITTED,
    QUERY_RAISED,
    APPROVED,
    PARTIALLY_APPROVED,
    REJECTED,
    SETTLED
}

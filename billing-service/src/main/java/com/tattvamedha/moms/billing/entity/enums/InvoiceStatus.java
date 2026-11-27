package com.tattvamedha.moms.billing.entity.enums;

/** Invoice lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum InvoiceStatus {
    DRAFT,
    ISSUED,
    PARTIALLY_PAID,
    PAID,
    CANCELLED
}

package com.tattvamedha.moms.billing.entity.enums;

/** Invoice type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum InvoiceType {
    OPD,
    IPD,
    PHARMACY,
    EMERGENCY,
    MISC
}

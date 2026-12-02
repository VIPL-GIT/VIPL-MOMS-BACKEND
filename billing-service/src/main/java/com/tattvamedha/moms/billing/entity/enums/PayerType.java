package com.tattvamedha.moms.billing.entity.enums;

/** Who pays. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PayerType {
    SELF,
    INSURANCE,
    CORPORATE,
    GOVERNMENT_SCHEME,
    TPA,
    OTHER
}

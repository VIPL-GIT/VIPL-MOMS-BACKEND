package com.tattvamedha.moms.pharmacy.entity.enums;

/** Pharmacy store type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum StoreType {
    OPD,
    IPD,
    EMERGENCY,
    OT,
    CENTRAL
}

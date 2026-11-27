package com.tattvamedha.moms.pharmacy.entity.enums;

/** Dispensation status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DispensationStatus {
    COMPLETED,
    PARTIALLY_RETURNED,
    RETURNED
}

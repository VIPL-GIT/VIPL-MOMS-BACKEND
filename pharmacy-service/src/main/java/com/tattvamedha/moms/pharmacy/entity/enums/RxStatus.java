package com.tattvamedha.moms.pharmacy.entity.enums;

/** Pharmacy prescription status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum RxStatus {
    PENDING,
    PARTIALLY_DISPENSED,
    DISPENSED,
    CANCELLED
}

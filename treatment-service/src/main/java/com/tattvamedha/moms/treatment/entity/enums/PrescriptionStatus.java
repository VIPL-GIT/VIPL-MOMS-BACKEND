package com.tattvamedha.moms.treatment.entity.enums;

/** Prescription lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PrescriptionStatus {
    ISSUED,
    PARTIALLY_DISPENSED,
    DISPENSED,
    CANCELLED
}

package com.tattvamedha.moms.admission.entity.enums;

/** Admission lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AdmissionStatus {
    ADMITTED,
    DISCHARGE_INITIATED,
    DISCHARGED,
    CANCELLED
}

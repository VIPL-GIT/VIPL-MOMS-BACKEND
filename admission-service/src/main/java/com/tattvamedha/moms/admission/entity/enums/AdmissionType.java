package com.tattvamedha.moms.admission.entity.enums;

/** Admission type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AdmissionType {
    ELECTIVE,
    EMERGENCY,
    DAYCARE,
    MATERNITY,
    TRANSFER_IN
}

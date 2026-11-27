package com.tattvamedha.moms.admission.entity.enums;

/** Emergency visit lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum EmergencyStatus {
    WAITING_TRIAGE,
    TRIAGED,
    UNDER_TREATMENT,
    OBSERVATION,
    ADMITTED,
    DISCHARGED,
    REFERRED,
    LAMA,
    DECEASED
}

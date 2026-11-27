package com.tattvamedha.moms.admission.entity.enums;

/** Where the admission originated. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AdmissionSource {
    OPD,
    EMERGENCY,
    DIRECT,
    REFERRAL
}

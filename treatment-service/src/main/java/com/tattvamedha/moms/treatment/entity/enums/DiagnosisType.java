package com.tattvamedha.moms.treatment.entity.enums;

/** Diagnosis certainty. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DiagnosisType {
    PROVISIONAL,
    FINAL,
    DIFFERENTIAL
}

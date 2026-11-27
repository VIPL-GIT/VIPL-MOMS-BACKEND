package com.tattvamedha.moms.treatment.entity.enums;

/** Diagnosis record status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DiagnosisStatus {
    ACTIVE,
    RESOLVED,
    ENTERED_IN_ERROR,
    /** Replaced by an amendment after the encounter was completed; kept unchanged for the record. */
    SUPERSEDED
}

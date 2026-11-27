package com.tattvamedha.moms.records.entity.enums;

/** Origin of the document. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DocumentSource {
    INTERNAL,
    EXTERNAL,
    PATIENT_UPLOADED
}

package com.tattvamedha.moms.records.entity.enums;

/** Clinical document type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DocumentType {
    DISCHARGE_SUMMARY,
    LAB_REPORT,
    IMAGING_REPORT,
    PRESCRIPTION,
    REFERRAL_LETTER,
    CONSENT_FORM,
    EXTERNAL_RECORD,
    OPERATIVE_NOTE,
    OTHER
}

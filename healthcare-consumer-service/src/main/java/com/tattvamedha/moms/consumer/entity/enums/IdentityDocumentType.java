package com.tattvamedha.moms.consumer.entity.enums;

/** Identity document type (only the last 4 characters are stored). Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum IdentityDocumentType {
    AADHAAR,
    PAN,
    PASSPORT,
    VOTER_ID,
    DRIVING_LICENCE,
    RATION_CARD,
    OTHER
}

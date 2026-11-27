package com.tattvamedha.moms.treatment.entity.enums;

/** Route of administration. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Route {
    ORAL,
    IV,
    IM,
    SC,
    TOPICAL,
    INHALATION,
    SUBLINGUAL,
    RECTAL,
    OPHTHALMIC,
    OTIC,
    NASAL,
    OTHER
}

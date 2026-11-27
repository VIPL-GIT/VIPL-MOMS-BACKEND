package com.tattvamedha.moms.medicine.entity.enums;

/** Pharmaceutical form. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DosageForm {
    TABLET,
    CAPSULE,
    SYRUP,
    SUSPENSION,
    INJECTION,
    INFUSION,
    OINTMENT,
    CREAM,
    GEL,
    DROPS,
    INHALER,
    POWDER,
    SUPPOSITORY,
    PATCH,
    SPRAY,
    OTHER
}

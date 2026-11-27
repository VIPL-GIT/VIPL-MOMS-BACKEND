package com.tattvamedha.moms.medicine.entity.enums;

/** Formulary status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum MedicineStatus {
    ACTIVE,
    INACTIVE,
    DISCONTINUED
}

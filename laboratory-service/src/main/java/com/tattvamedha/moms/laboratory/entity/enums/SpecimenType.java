package com.tattvamedha.moms.laboratory.entity.enums;

/** Specimen type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum SpecimenType {
    WHOLE_BLOOD,
    SERUM,
    PLASMA,
    URINE,
    STOOL,
    SPUTUM,
    CSF,
    SWAB,
    TISSUE,
    BODY_FLUID,
    OTHER
}

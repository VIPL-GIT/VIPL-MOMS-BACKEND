package com.tattvamedha.moms.treatment.entity.enums;

/** Encounter setting. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum EncounterType {
    OPD,
    EMERGENCY,
    IPD,
    DAYCARE,
    TELECONSULTATION
}

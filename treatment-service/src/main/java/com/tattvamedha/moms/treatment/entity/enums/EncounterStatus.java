package com.tattvamedha.moms.treatment.entity.enums;

/** Encounter lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum EncounterStatus {
    IN_PROGRESS,
    COMPLETED,
    CANCELLED
}

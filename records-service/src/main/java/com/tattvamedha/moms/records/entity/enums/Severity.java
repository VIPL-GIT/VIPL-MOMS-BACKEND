package com.tattvamedha.moms.records.entity.enums;

/** Reaction severity. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Severity {
    MILD,
    MODERATE,
    SEVERE,
    LIFE_THREATENING,
    UNKNOWN
}

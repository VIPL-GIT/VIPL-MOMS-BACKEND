package com.tattvamedha.moms.records.entity.enums;

/** Verification status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Verification {
    UNCONFIRMED,
    CONFIRMED,
    REFUTED
}

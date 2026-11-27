package com.tattvamedha.moms.consumer.entity.enums;

/** Marital status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum MaritalStatus {
    SINGLE,
    MARRIED,
    DIVORCED,
    WIDOWED,
    SEPARATED,
    UNKNOWN
}

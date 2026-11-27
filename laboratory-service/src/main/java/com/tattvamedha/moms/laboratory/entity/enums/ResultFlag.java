package com.tattvamedha.moms.laboratory.entity.enums;

/** Interpretation flag. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ResultFlag {
    NORMAL,
    LOW,
    HIGH,
    CRITICAL_LOW,
    CRITICAL_HIGH,
    ABNORMAL
}

package com.tattvamedha.moms.radiology.entity.enums;

/** Clinical urgency. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Priority {
    ROUTINE,
    URGENT,
    STAT
}

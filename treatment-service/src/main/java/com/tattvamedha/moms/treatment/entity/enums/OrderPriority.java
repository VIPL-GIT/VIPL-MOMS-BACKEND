package com.tattvamedha.moms.treatment.entity.enums;

/** Clinical urgency. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum OrderPriority {
    ROUTINE,
    URGENT,
    STAT
}

package com.tattvamedha.moms.treatment.entity.enums;

/** Surgery lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum SurgeryStatus {
    SCHEDULED,
    PRE_OP_CLEARED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    POSTPONED
}

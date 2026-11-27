package com.tattvamedha.moms.records.entity.enums;

/** Clinical record status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum RecordStatus {
    ACTIVE,
    INACTIVE,
    RESOLVED,
    ENTERED_IN_ERROR
}

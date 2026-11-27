package com.tattvamedha.moms.consumer.entity.enums;

/** Patient master lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PatientStatus {
    ACTIVE,
    INACTIVE,
    MERGED,
    DECEASED
}

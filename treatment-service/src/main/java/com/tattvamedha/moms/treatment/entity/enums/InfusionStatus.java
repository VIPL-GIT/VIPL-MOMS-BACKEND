package com.tattvamedha.moms.treatment.entity.enums;

/** Infusion state. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum InfusionStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    STOPPED
}

package com.tattvamedha.moms.treatment.entity.enums;

/** Infusion event. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum InfusionEventType {
    STARTED,
    MONITORED,
    PAUSED,
    RESUMED,
    COMPLETED,
    STOPPED
}

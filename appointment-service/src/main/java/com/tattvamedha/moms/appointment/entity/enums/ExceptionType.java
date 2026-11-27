package com.tattvamedha.moms.appointment.entity.enums;

/** Reason a schedule is unavailable. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ExceptionType {
    LEAVE,
    HOLIDAY,
    BLOCKED,
    EMERGENCY_DUTY,
    CONFERENCE
}

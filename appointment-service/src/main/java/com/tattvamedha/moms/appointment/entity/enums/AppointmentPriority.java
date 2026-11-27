package com.tattvamedha.moms.appointment.entity.enums;

/** Queue priority. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AppointmentPriority {
    NORMAL,
    PRIORITY,
    SENIOR_CITIZEN,
    EMERGENCY
}

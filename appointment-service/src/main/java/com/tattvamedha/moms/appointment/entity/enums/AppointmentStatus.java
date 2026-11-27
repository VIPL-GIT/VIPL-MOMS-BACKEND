package com.tattvamedha.moms.appointment.entity.enums;

/** Appointment lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AppointmentStatus {
    BOOKED,
    CHECKED_IN,
    IN_CONSULTATION,
    COMPLETED,
    CANCELLED,
    NO_SHOW,
    RESCHEDULED
}

package com.tattvamedha.moms.appointment.entity.enums;

/** Appointment lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AppointmentStatus {
    /** Slot held while the patient pays online; becomes BOOKED when paid, CANCELLED when the hold expires. */
    PENDING_PAYMENT,
    BOOKED,
    CHECKED_IN,
    IN_CONSULTATION,
    COMPLETED,
    CANCELLED,
    NO_SHOW,
    RESCHEDULED
}

package com.tattvamedha.moms.appointment.entity.enums;

/** Booking channel. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum BookingSource {
    WALK_IN,
    PHONE,
    FRONT_DESK,
    ONLINE,
    REFERRAL,
    PATIENT_PORTAL
}

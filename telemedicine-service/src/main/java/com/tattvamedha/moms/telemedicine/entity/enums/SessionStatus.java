package com.tattvamedha.moms.telemedicine.entity.enums;

/** Teleconsultation lifecycle. */
public enum SessionStatus {
    /** Created for a booked appointment; nobody has joined yet. */
    SCHEDULED,
    /** One side has joined and is waiting for the other. */
    WAITING,
    /** Doctor and patient (or assisting staff with the patient) are both in the room. */
    LIVE,
    ENDED,
    CANCELLED;

    public boolean open() {
        return this == SCHEDULED || this == WAITING || this == LIVE;
    }
}

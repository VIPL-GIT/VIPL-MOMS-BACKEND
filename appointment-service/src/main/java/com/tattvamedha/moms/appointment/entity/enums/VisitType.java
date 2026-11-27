package com.tattvamedha.moms.appointment.entity.enums;

/** Type of OPD visit. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum VisitType {
    NEW,
    FOLLOW_UP,
    REVIEW,
    TELECONSULTATION,
    PROCEDURE
}

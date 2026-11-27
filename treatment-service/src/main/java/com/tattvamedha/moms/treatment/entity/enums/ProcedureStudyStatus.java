package com.tattvamedha.moms.treatment.entity.enums;

/** Work on one procedure order: performed, interpreted, then verified by a different clinician and released. */
public enum ProcedureStudyStatus {
    ORDERED,
    PERFORMED,
    REPORTED,
    VERIFIED,
    CANCELLED
}

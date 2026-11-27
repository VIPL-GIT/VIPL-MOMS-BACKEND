package com.tattvamedha.moms.radiology.entity.enums;

/** Imaging order lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ImagingStatus {
    ORDERED,
    SCHEDULED,
    /** The patient is in the room and the examination has started. */
    IN_PROGRESS,
    PERFORMED,
    REPORTED,
    VERIFIED,
    CANCELLED
}

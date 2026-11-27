package com.tattvamedha.moms.treatment.entity.enums;

/** Clinical order lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum OrderStatus {
    ORDERED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED
}

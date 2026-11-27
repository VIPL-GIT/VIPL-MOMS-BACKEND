package com.tattvamedha.moms.records.entity.enums;

/** Clinical alert. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AlertType {
    ALLERGY,
    INFECTION_CONTROL,
    FALL_RISK,
    DNR,
    PREGNANCY,
    BLEEDING_RISK,
    VIP,
    OTHER
}

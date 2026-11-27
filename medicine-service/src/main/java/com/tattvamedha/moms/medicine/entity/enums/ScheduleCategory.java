package com.tattvamedha.moms.medicine.entity.enums;

/** Indian Drugs & Cosmetics Rules schedule (as recorded by the hospital). Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ScheduleCategory {
    OTC,
    H,
    H1,
    X,
    G,
    NONE
}

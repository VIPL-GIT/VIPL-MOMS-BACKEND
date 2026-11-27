package com.tattvamedha.moms.treatment.entity.enums;

/** Clinical order category. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum OrderType {
    LAB,
    RADIOLOGY,
    PROCEDURE,
    NURSING,
    DIET
}

package com.tattvamedha.moms.records.entity.enums;

/** Allergen category. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AllergyCategory {
    MEDICATION,
    FOOD,
    ENVIRONMENTAL,
    BIOLOGIC,
    OTHER
}

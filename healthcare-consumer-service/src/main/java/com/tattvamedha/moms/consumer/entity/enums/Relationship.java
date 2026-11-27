package com.tattvamedha.moms.consumer.entity.enums;

/** Relationship to patient. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Relationship {
    SPOUSE,
    PARENT,
    CHILD,
    SIBLING,
    GRANDPARENT,
    RELATIVE,
    FRIEND,
    LEGAL_GUARDIAN,
    OTHER
}

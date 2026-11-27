package com.tattvamedha.moms.consumer.entity.enums;

/** Patient contact role. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ContactType {
    EMERGENCY,
    GUARDIAN,
    NEXT_OF_KIN,
    FAMILY,
    ATTENDANT
}

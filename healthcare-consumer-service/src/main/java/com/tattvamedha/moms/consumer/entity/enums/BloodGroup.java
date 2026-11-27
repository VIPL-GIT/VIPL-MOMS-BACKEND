package com.tattvamedha.moms.consumer.entity.enums;

/** ABO/Rh blood group. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum BloodGroup {
    A_POS,
    A_NEG,
    B_POS,
    B_NEG,
    AB_POS,
    AB_NEG,
    O_POS,
    O_NEG,
    UNKNOWN
}

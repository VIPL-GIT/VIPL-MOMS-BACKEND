package com.tattvamedha.moms.inventory.entity.enums;

/** Stock movement. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum MovementType {
    RECEIPT,
    ISSUE,
    ADJUSTMENT_IN,
    ADJUSTMENT_OUT,
    RETURN,
    EXPIRY_WRITE_OFF,
    TRANSFER_OUT,
    TRANSFER_IN
}

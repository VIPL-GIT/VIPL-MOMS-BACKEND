package com.tattvamedha.moms.inventory.entity.enums;

/** Master status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum MasterStatus {
    ACTIVE,
    INACTIVE,
    BLACKLISTED
}

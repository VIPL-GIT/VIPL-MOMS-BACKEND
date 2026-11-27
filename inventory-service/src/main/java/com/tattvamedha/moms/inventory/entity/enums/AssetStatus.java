package com.tattvamedha.moms.inventory.entity.enums;

/** Asset status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AssetStatus {
    IN_SERVICE,
    UNDER_MAINTENANCE,
    OUT_OF_ORDER,
    CONDEMNED
}

package com.tattvamedha.moms.inventory.entity.enums;

/** Purchase order lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PurchaseOrderStatus {
    DRAFT,
    APPROVED,
    SENT,
    PARTIALLY_RECEIVED,
    RECEIVED,
    CLOSED,
    CANCELLED
}

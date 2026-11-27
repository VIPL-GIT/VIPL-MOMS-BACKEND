package com.tattvamedha.moms.inventory.entity.enums;

/** Purchase requisition lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum RequisitionStatus {
    DRAFT,
    SUBMITTED,
    APPROVED,
    REJECTED,
    ORDERED,
    CANCELLED
}

package com.tattvamedha.moms.integration.entity.enums;

/** Webhook delivery status. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DeliveryStatus {
    PENDING,
    DELIVERED,
    FAILED,
    DEAD
}

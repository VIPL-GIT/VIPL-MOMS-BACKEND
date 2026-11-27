package com.tattvamedha.moms.auth.entity.enums;

/** Lifecycle for self-service and administrator-assisted contact changes. */
public enum ContactChangeStatus {
    OLD_CONTACT_PENDING,
    OLD_CONTACT_VERIFIED,
    NEW_CONTACT_PENDING,
    COMPLETED,
    EXPIRED,
    CANCELLED,
    FAILED,
    EMERGENCY_COMPLETED
}

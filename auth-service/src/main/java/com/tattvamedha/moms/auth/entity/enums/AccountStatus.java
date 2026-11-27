package com.tattvamedha.moms.auth.entity.enums;

/** User account lifecycle states. */
public enum AccountStatus {
    PENDING_ACTIVATION,
    FIRST_LOGIN_SETUP_REQUIRED,
    ACTIVE,
    BLOCKED,
    LOCKED,
    SUSPENDED,
    DISABLED,
    EXPIRED,
    ARCHIVED
}

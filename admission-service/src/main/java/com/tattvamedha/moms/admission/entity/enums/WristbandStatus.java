package com.tattvamedha.moms.admission.entity.enums;

/** Wristband state. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum WristbandStatus {
    ACTIVE,
    REPLACED,
    REVOKED
}

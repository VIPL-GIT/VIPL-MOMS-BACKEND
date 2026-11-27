package com.tattvamedha.moms.consumer.entity.enums;

/** Consent state. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ConsentStatus {
    GRANTED,
    WITHDRAWN,
    EXPIRED
}

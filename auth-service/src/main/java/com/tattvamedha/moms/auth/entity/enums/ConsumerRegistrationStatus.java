package com.tattvamedha.moms.auth.entity.enums;

/** Healthcare-user-consumer self-registration states. */
public enum ConsumerRegistrationStatus {
    OTP_PENDING,
    OTP_VERIFIED,
    COMPLETED,
    EXPIRED,
    CANCELLED,
    FAILED
}

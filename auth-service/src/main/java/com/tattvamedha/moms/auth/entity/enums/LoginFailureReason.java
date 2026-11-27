package com.tattvamedha.moms.auth.entity.enums;

/** Internal login failure reason; public responses remain intentionally generic. */
public enum LoginFailureReason {
    USER_NOT_FOUND,
    ACCOUNT_NOT_ACTIVE,
    ACCOUNT_LOCKED,
    FIRST_LOGIN_SETUP_REQUIRED,
    INVALID_PASSWORD,
    INVALID_OTP,
    OTP_EXPIRED,
    TOO_MANY_ATTEMPTS,
    // Retained only so historical rows written before face/passkey login was removed still load.
    FACE_NOT_ENROLLED,
    FACE_NOT_MATCHED,
    LIVENESS_FAILED,
    NETWORK_NOT_ALLOWED,
    DEVICE_NOT_ALLOWED,
    TOKEN_INVALID,
    TOKEN_EXPIRED,
    UNKNOWN
}

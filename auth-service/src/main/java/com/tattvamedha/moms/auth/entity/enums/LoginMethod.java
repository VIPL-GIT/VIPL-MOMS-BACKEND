package com.tattvamedha.moms.auth.entity.enums;

/** Supported completed authentication methods. */
public enum LoginMethod {
    OTP,
    PASSWORD,
    // Retained only so historical rows written before face/passkey login was removed still load.
    FACE,
    FIRST_LOGIN_SETUP,
    // Legacy (see FACE).
    PASSKEY
}

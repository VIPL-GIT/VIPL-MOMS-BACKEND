package com.tattvamedha.moms.auth.entity.enums;

/** Consent records captured by the Auth Service. */
public enum ConsentType {
    TERMS_OF_USE,
    PRIVACY_POLICY,
    // Retained only so historical rows written before face/passkey login was removed still load.
    BIOMETRIC_AUTHENTICATION
}

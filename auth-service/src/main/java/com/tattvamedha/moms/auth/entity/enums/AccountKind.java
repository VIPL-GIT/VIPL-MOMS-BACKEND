package com.tattvamedha.moms.auth.entity.enums;

/**
 * The two kinds of sign-in account. A mobile number or email is unique within each kind, so the same person may hold
 * a patient account (Swastya app) and a staff account (web portal, MOMS Staff app) with the same contacts.
 */
public enum AccountKind {
    PATIENT,
    WORKFORCE;

    public static AccountKind of(UserType type) {
        return type == UserType.HEALTHCARE_USER_CONSUMER ? PATIENT : WORKFORCE;
    }
}

package com.tattvamedha.moms.telemedicine.entity.enums;

/** How the patient's consent to a teleconsultation was obtained (Telemedicine Practice Guidelines 2020). */
public enum ConsentMode {
    /** The patient started the consultation (joined from the MOMS Patient app): consent is implied. */
    PATIENT_INITIATED,
    VERBAL,
    WRITTEN,
    ELECTRONIC
}

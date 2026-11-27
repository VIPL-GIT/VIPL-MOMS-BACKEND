package com.tattvamedha.moms.consumer.entity.enums;

/** Category of consent. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ConsentType {
    GENERAL_TREATMENT,
    DATA_SHARING_ABDM,
    DATA_SHARING_INSURER,
    RESEARCH,
    SMS_COMMUNICATION,
    EMAIL_COMMUNICATION,
    WHATSAPP_COMMUNICATION,
    TELECONSULTATION
}

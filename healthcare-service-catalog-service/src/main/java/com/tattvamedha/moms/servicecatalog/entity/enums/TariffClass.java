package com.tattvamedha.moms.servicecatalog.entity.enums;

/** Tariff / payer class used for price resolution. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum TariffClass {
    GENERAL,
    SEMI_PRIVATE,
    PRIVATE,
    ICU,
    INSURANCE,
    CORPORATE,
    GOVERNMENT_SCHEME,
    STAFF
}

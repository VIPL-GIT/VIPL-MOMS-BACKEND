package com.tattvamedha.moms.consumer.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Phase 20: a mobile typed the way people write it finds the patient (mobiles are stored as 10 digits). */
class PatientSearchTermsTest {

    @Test
    void phoneNumbersWithCountryCodeSpacesOrTrunkZeroBecomeTenDigits() {
        assertThat(PatientSearchQuery.terms("+91 99999 20261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("+91-99999-20261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("(+91) 99999.20261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("919999920261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("09999920261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("99999 20261")).containsExactly("9999920261");
    }

    @Test
    void namesUhidsAndPartialNumbersAreUnchanged() {
        assertThat(PatientSearchQuery.terms("TEST p20")).containsExactly("test", "p20");
        assertThat(PatientSearchQuery.terms("9999920261")).containsExactly("9999920261");
        assertThat(PatientSearchQuery.terms("20261")).containsExactly("20261");
        assertThat(PatientSearchQuery.terms("2026-000005")).containsExactly("2026-000005");
        assertThat(PatientSearchQuery.terms("UHID-2026-000005")).containsExactly("uhid-2026-000005");
        assertThat(PatientSearchQuery.terms("+9")).containsExactly("+9");
    }
}

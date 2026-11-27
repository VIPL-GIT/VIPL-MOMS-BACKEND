package com.tattvamedha.moms.auth.util;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class IdentityNormalizerTest {
    @Test
    void shouldNormalizeLoginIdentifiers() {
        assertEquals("doctor.one", IdentityNormalizer.username(" Doctor.One "));
        assertEquals("doctor@example.com", IdentityNormalizer.email(" Doctor@Example.COM "));
        assertEquals("+919876543210", IdentityNormalizer.mobile("+91 98765-43210"));
    }
}

package com.tattvamedha.moms.auth.security;

import static org.junit.jupiter.api.Assertions.*;
import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import org.junit.jupiter.api.Test;

class SecureHashServiceTest {
    @Test
    void shouldHashAndCompareWithoutStoringRawSecret() {
        AuthSecurityProperties properties = new AuthSecurityProperties();
        properties.setHashPepper("test-pepper-that-is-longer-than-thirty-two-characters");
        SecureHashService service = new SecureHashService(properties);

        String hash = service.hash("123456");

        assertNotEquals("123456", hash);
        assertTrue(service.matches("123456", hash));
        assertFalse(service.matches("654321", hash));
    }
}

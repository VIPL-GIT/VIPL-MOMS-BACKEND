package com.tattvamedha.moms.notification.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import org.junit.jupiter.api.Test;

class RecipientNormalizerTest {
    private final RecipientNormalizer normalizer = new RecipientNormalizer();

    @Test void normalizesIndianMobile() {
        assertEquals("+919876543210", normalizer.normalize(NotificationChannel.SMS, "98765 43210"));
    }
    @Test void normalizesEmail() {
        assertEquals("user@example.com", normalizer.normalize(NotificationChannel.EMAIL, " User@Example.COM "));
    }
    @Test void rejectsInvalidMobile() {
        assertThrows(NotificationValidationException.class,
                () -> normalizer.normalize(NotificationChannel.WHATSAPP, "123"));
    }
}

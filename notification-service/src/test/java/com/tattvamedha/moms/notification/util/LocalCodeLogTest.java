package com.tattvamedha.moms.notification.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.config.ProductionSecretsGuard;
import com.tattvamedha.moms.notification.entity.Notification;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LocalCodeLogTest {

    private static NotificationDelivery delivery(NotificationType type, NotificationChannel channel, String to, Map<String, Object> vars) {
        Notification n = new Notification();
        n.setNotificationType(type);
        NotificationDelivery d = new NotificationDelivery();
        d.setNotification(n);
        d.setChannel(channel);
        d.setNormalizedDestination(to);
        d.setVariables(vars);
        d.setBody("Your code is " + vars.getOrDefault("otp", "-"));
        return d;
    }

    @Test
    void codesAreLoggedOnlyWhenSwitchedOnAndTheDestinationIsMasked() {
        NotificationProperties props = new NotificationProperties();
        LocalCodeLog codes = new LocalCodeLog(props, new RecipientNormalizer());
        NotificationDelivery sms = delivery(NotificationType.REGISTRATION_OTP, NotificationChannel.SMS, "+919000000001", Map.of("otp", "482913"));

        assertNull(codes.record(sms), "off by default");

        props.setDevLogCodes(true);
        String line = codes.record(sms);
        assertTrue(line.contains("code=482913"), line);
        assertTrue(line.contains("to=***0001"), line);
        assertFalse(line.contains("9000000001"), line);

        // Patient record-link codes too, and nothing for ordinary messages.
        assertTrue(codes.record(delivery(NotificationType.PATIENT_LINK_OTP, NotificationChannel.EMAIL, "qa.patient@example.com", Map.of("otp", "111222"))).contains("code=111222"));
        assertNull(codes.record(delivery(NotificationType.APPOINTMENT_CONFIRMED, NotificationChannel.EMAIL, "qa.patient@example.com", Map.of("doctor", "Dr A"))));
    }

    /** Local QA 5 Dec 2026: record-link and contact-verification codes stayed readable after sending. */
    @Test
    void everyCodeMessageIsRedactedAfterSending() {
        SensitivePayloadPolicy policy = new SensitivePayloadPolicy();
        for (NotificationType t : new NotificationType[] {NotificationType.PATIENT_LINK_OTP, NotificationType.CONTACT_VERIFICATION_OTP,
                NotificationType.CONTACT_CHANGE_NEW_OTP, NotificationType.LOGIN_OTP}) {
            NotificationDelivery d = delivery(t, NotificationChannel.EMAIL, "a@example.com", Map.of("otp", "123456"));
            policy.redactAfterProviderSubmission(d);
            assertEquals(SensitivePayloadPolicy.REDACTED, d.getBody(), t.name());
            assertTrue(d.getVariables().isEmpty(), t.name());
        }
        // A message of another type that still carries a code is redacted as well.
        NotificationDelivery general = delivery(NotificationType.GENERAL, NotificationChannel.SMS, "+919000000002", Map.of("otp", "654321"));
        policy.redactAfterProviderSubmission(general);
        assertEquals(SensitivePayloadPolicy.REDACTED, general.getBody());
        // Ordinary messages keep their text.
        NotificationDelivery appt = delivery(NotificationType.APPOINTMENT_CONFIRMED, NotificationChannel.EMAIL, "a@example.com", Map.of("doctor", "Dr A"));
        policy.redactAfterProviderSubmission(appt);
        assertEquals("Your code is -", appt.getBody());
    }

    @Test
    void theCodeLogIsRefusedOutsideLocalDevAndTest() {
        NotificationProperties props = new NotificationProperties();
        props.getProviders().setWebhookToken("a-random-webhook-token-of-enough-length");
        props.setDevLogCodes(true);
        assertThrows(IllegalStateException.class, () -> new ProductionSecretsGuard(props, "production", "", ""));
        new ProductionSecretsGuard(props, "local", "", ""); // allowed locally
    }
}

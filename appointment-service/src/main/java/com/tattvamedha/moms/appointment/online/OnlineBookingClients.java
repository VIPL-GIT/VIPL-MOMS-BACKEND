package com.tattvamedha.moms.appointment.online;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/** Calls this service makes for online booking: hospital-service (is online booking on?) and billing-service (payments). */
@Component
public class OnlineBookingClients {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final InternalServiceClient client;

    public OnlineBookingClients(InternalServiceClient client) {
        this.client = client;
    }

    /** Effective public/booking switches of a hospital (platform → organisation → hospital), from hospital-service. */
    public Map<String, Object> bookingSettings(UUID tenantId, UUID hospitalId) {
        return client.getOptional("hospital-service", "/api/v1/internal/discovery/facilities/" + hospitalId + "/booking",
                tenantId, hospitalId, MAP).orElseThrow(() -> new ResourceNotFoundException("Hospital"));
    }

    public Map<String, Object> createIntent(UUID tenantId, UUID hospitalId, UUID appointmentId, UUID patientId, UUID userId,
                                            BigDecimal amount, String description, Instant expiresAt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appointmentId", appointmentId);
        body.put("patientId", patientId);
        body.put("userId", userId);
        body.put("amount", amount);
        body.put("description", description);
        body.put("expiresAt", expiresAt == null ? null : expiresAt.toString());
        return client.post("billing-service", "/api/v1/billing/internal/payment-intents", tenantId, hospitalId,
                "payment-intent:" + appointmentId, body, MAP);
    }

    public Map<String, Object> intent(UUID tenantId, UUID hospitalId, UUID intentId) {
        return client.getOptional("billing-service", "/api/v1/billing/internal/payment-intents/" + intentId, tenantId, hospitalId, MAP)
                .orElseThrow(() -> new ResourceNotFoundException("Payment"));
    }

    public Map<String, Object> refund(UUID tenantId, UUID hospitalId, UUID intentId, String reason) {
        return client.post("billing-service", "/api/v1/billing/internal/payment-intents/" + intentId + "/refund", tenantId, hospitalId,
                "payment-refund:" + intentId, Map.of("reason", reason == null ? "Appointment cancelled" : reason), MAP);
    }

    public static boolean flag(Map<String, Object> m, String key) {
        return m != null && Boolean.TRUE.equals(m.get(key));
    }
}

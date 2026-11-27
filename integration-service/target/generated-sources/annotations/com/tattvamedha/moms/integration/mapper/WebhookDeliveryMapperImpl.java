package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.response.WebhookDeliveryResponse;
import com.tattvamedha.moms.integration.entity.WebhookDelivery;
import com.tattvamedha.moms.integration.entity.WebhookSubscription;
import com.tattvamedha.moms.integration.entity.enums.DeliveryStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:46+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class WebhookDeliveryMapperImpl implements WebhookDeliveryMapper {

    @Override
    public WebhookDeliveryResponse toResponse(WebhookDelivery entity) {
        if ( entity == null ) {
            return null;
        }

        UUID subscriptionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID eventId = null;
        String eventType = null;
        String payload = null;
        DeliveryStatus status = null;
        Integer attempts = null;
        Instant nextAttemptAt = null;
        Integer lastResponseCode = null;
        String lastError = null;
        Instant deliveredAt = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        subscriptionId = entitySubscriptionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        eventId = entity.getEventId();
        eventType = entity.getEventType();
        payload = entity.getPayload();
        status = entity.getStatus();
        attempts = entity.getAttempts();
        nextAttemptAt = entity.getNextAttemptAt();
        lastResponseCode = entity.getLastResponseCode();
        lastError = entity.getLastError();
        deliveredAt = entity.getDeliveredAt();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        WebhookDeliveryResponse webhookDeliveryResponse = new WebhookDeliveryResponse( id, tenantId, hospitalId, subscriptionId, eventId, eventType, payload, status, attempts, nextAttemptAt, lastResponseCode, lastError, deliveredAt, createdAt, updatedAt, version );

        return webhookDeliveryResponse;
    }

    private UUID entitySubscriptionId(WebhookDelivery webhookDelivery) {
        WebhookSubscription subscription = webhookDelivery.getSubscription();
        if ( subscription == null ) {
            return null;
        }
        return subscription.getId();
    }
}

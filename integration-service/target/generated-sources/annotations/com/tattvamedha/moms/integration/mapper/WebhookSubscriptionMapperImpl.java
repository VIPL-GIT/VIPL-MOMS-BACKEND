package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.response.WebhookSubscriptionResponse;
import com.tattvamedha.moms.integration.entity.WebhookSubscription;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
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
public class WebhookSubscriptionMapperImpl implements WebhookSubscriptionMapper {

    @Override
    public WebhookSubscriptionResponse toResponse(WebhookSubscription entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String name = null;
        String targetUrl = null;
        String eventTypes = null;
        String secretCiphertext = null;
        IntegrationStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        name = entity.getName();
        targetUrl = entity.getTargetUrl();
        eventTypes = entity.getEventTypes();
        secretCiphertext = entity.getSecretCiphertext();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        WebhookSubscriptionResponse webhookSubscriptionResponse = new WebhookSubscriptionResponse( id, tenantId, hospitalId, name, targetUrl, eventTypes, secretCiphertext, status, createdAt, updatedAt, version );

        return webhookSubscriptionResponse;
    }
}

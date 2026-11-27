package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.dto.OperationResponse;
import com.tattvamedha.moms.notification.dto.ProviderStatusWebhookRequest;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.exception.WebhookAuthenticationException;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import com.tattvamedha.moms.notification.service.ProviderWebhookService;
import com.tattvamedha.moms.notification.util.SecurityUtils;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ProviderWebhookServiceImpl implements ProviderWebhookService {
    private final NotificationDeliveryRepository deliveries;
    private final NotificationProperties properties;
    private final NotificationAggregateService aggregateService;
    private final AuditService auditService;

    public ProviderWebhookServiceImpl(NotificationDeliveryRepository deliveries,
                                      NotificationProperties properties,
                                      NotificationAggregateService aggregateService,
                                      AuditService auditService) {
        this.deliveries = deliveries;
        this.properties = properties;
        this.aggregateService = aggregateService;
        this.auditService = auditService;
    }

    @Override
    public OperationResponse update(NotificationChannel channel, String provider, String token,
                                    ProviderStatusWebhookRequest request) {
        if (!SecurityUtils.constantTimeEquals(properties.getProviders().getWebhookToken(), token)) {
            throw new WebhookAuthenticationException("Provider webhook token is invalid");
        }
        if (!isWebhookStatus(request.status())) {
            throw new NotificationValidationException("INVALID_PROVIDER_STATUS", "Provider status must be SENT, DELIVERED, READ or FAILED");
        }
        NotificationDelivery delivery = deliveries.findFirstByProviderMessageId(request.providerMessageId())
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found for provider message ID"));
        if (delivery.getChannel() != channel) {
            throw new NotificationValidationException("WEBHOOK_CHANNEL_MISMATCH", "Webhook channel does not match the delivery channel");
        }
        if (delivery.getProviderName() != null && provider != null
                && !delivery.getProviderName().equalsIgnoreCase(provider)) {
            throw new NotificationValidationException("WEBHOOK_PROVIDER_MISMATCH", "Webhook provider does not match the delivery provider");
        }

        Instant occurredAt = request.occurredAt() == null ? Instant.now() : request.occurredAt();
        DeliveryStatus previous = delivery.getStatus();
        if (!isRegressive(previous, request.status())) {
            delivery.setStatus(request.status());
            switch (request.status()) {
                case SENT -> delivery.setSentAt(delivery.getSentAt() == null ? occurredAt : delivery.getSentAt());
                case DELIVERED -> {
                    delivery.setSentAt(delivery.getSentAt() == null ? occurredAt : delivery.getSentAt());
                    delivery.setDeliveredAt(occurredAt);
                }
                case READ -> {
                    delivery.setSentAt(delivery.getSentAt() == null ? occurredAt : delivery.getSentAt());
                    delivery.setDeliveredAt(delivery.getDeliveredAt() == null ? occurredAt : delivery.getDeliveredAt());
                    delivery.setReadAt(occurredAt);
                }
                case FAILED -> {
                    delivery.setFailedAt(occurredAt);
                    delivery.setFailureCode(request.failureCode());
                    delivery.setFailureMessage(request.failureMessage());
                }
                default -> { }
            }
            deliveries.save(delivery);
            aggregateService.recompute(delivery.getNotification().getId());
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("provider", provider);
        details.put("previousStatus", previous.name());
        details.put("reportedStatus", request.status().name());
        details.put("applied", !isRegressive(previous, request.status()));
        if (request.metadata() != null) details.put("providerMetadata", request.metadata());
        auditService.record(delivery.getNotification().getId(), delivery.getId(), auditAction(request.status()),
                "provider:" + provider, delivery.getNotification().getCorrelationId(), details);
        return new OperationResponse(delivery.getId(), "PROVIDER_STATUS", delivery.getStatus().name(), Instant.now());
    }

    private boolean isWebhookStatus(DeliveryStatus status) {
        return status == DeliveryStatus.SENT || status == DeliveryStatus.DELIVERED
                || status == DeliveryStatus.READ || status == DeliveryStatus.FAILED;
    }

    private boolean isRegressive(DeliveryStatus current, DeliveryStatus incoming) {
        if (current == DeliveryStatus.READ) return incoming != DeliveryStatus.READ;
        if (current == DeliveryStatus.DELIVERED) return incoming == DeliveryStatus.SENT || incoming == DeliveryStatus.FAILED;
        return false;
    }

    private AuditAction auditAction(DeliveryStatus status) {
        return switch (status) {
            case DELIVERED -> AuditAction.DELIVERED;
            case READ -> AuditAction.READ;
            case FAILED -> AuditAction.FAILED;
            default -> AuditAction.SENT;
        };
    }
}

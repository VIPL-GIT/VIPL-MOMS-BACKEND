package com.tattvamedha.moms.notification.mapper;

import com.tattvamedha.moms.notification.dto.DeliveryResponse;
import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.NotificationSummaryResponse;
import com.tattvamedha.moms.notification.entity.Notification;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.util.RecipientNormalizer;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {
    private final RecipientNormalizer normalizer;

    public NotificationMapper(RecipientNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    public NotificationResponse toResponse(Notification notification, List<NotificationDelivery> deliveries) {
        return new NotificationResponse(
                notification.getId(), notification.getIdempotencyKey(), notification.getTenantId(),
                notification.getHospitalId(), notification.getExternalReference(), notification.getNotificationType(),
                notification.getPriority(), notification.getStatus(), notification.getScheduledAt(),
                notification.getRequestedBy(), notification.getCorrelationId(), notification.getMetadata(),
                notification.getCreatedAt(), notification.getUpdatedAt(),
                deliveries.stream().map(this::toDeliveryResponse).toList());
    }

    public NotificationSummaryResponse toSummary(Notification notification) {
        return new NotificationSummaryResponse(notification.getId(), notification.getIdempotencyKey(),
                notification.getNotificationType(), notification.getPriority(), notification.getStatus(),
                notification.getTenantId(), notification.getHospitalId(), notification.getExternalReference(),
                notification.getScheduledAt(), notification.getCreatedAt());
    }

    public DeliveryResponse toDeliveryResponse(NotificationDelivery delivery) {
        return new DeliveryResponse(delivery.getId(), delivery.getRecipientUserId(), delivery.getChannel(),
                normalizer.mask(delivery.getChannel(), delivery.getNormalizedDestination()), delivery.getStatus(),
                delivery.getAttemptCount(), delivery.getMaxAttempts(), delivery.getProviderName(),
                delivery.getProviderMessageId(), delivery.getNextAttemptAt(), delivery.getSentAt(),
                delivery.getDeliveredAt(), delivery.getReadAt(), delivery.getFailureCode(), delivery.getFailureMessage());
    }
}

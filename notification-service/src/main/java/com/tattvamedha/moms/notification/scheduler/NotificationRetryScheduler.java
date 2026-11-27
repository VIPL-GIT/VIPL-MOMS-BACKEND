package com.tattvamedha.moms.notification.scheduler;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.service.DeliveryDispatcher;
import java.time.Instant;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationRetryScheduler {
    private static final Logger log = LoggerFactory.getLogger(NotificationRetryScheduler.class);
    private final NotificationDeliveryRepository deliveries;
    private final DeliveryDispatcher dispatcher;
    private final NotificationProperties properties;

    public NotificationRetryScheduler(NotificationDeliveryRepository deliveries,
                                      DeliveryDispatcher dispatcher,
                                      NotificationProperties properties) {
        this.deliveries = deliveries;
        this.dispatcher = dispatcher;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${moms.notification.dispatcher.poll-interval:5000}")
    public void dispatchDueNotifications() {
        var ids = deliveries.findDueIds(Set.of(DeliveryStatus.QUEUED, DeliveryStatus.RETRY_SCHEDULED),
                Instant.now(), PageRequest.of(0, properties.getDispatcher().getBatchSize()));
        if (!ids.isEmpty()) log.debug("Dispatching {} due notification deliveries", ids.size());
        ids.forEach(deliveryId -> {
            try {
                dispatcher.dispatch(deliveryId);
            } catch (Exception ex) {
                log.error("Scheduled dispatch failed deliveryId={}", deliveryId, ex);
            }
        });
    }
}

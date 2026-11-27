package com.tattvamedha.moms.notification.event;

import com.tattvamedha.moms.notification.service.DeliveryDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationQueueListener {
    private static final Logger log = LoggerFactory.getLogger(NotificationQueueListener.class);
    private final DeliveryDispatcher dispatcher;

    public NotificationQueueListener(DeliveryDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onQueued(NotificationQueuedEvent event) {
        for (var deliveryId : event.deliveryIds()) {
            try {
                dispatcher.dispatch(deliveryId);
            } catch (Exception ex) {
                log.error("Immediate dispatch failed deliveryId={}; scheduler will retry", deliveryId, ex);
            }
        }
    }
}

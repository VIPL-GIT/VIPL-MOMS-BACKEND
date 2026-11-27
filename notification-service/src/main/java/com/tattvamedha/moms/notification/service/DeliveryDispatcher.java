package com.tattvamedha.moms.notification.service;

import java.util.UUID;

public interface DeliveryDispatcher {
    void dispatch(UUID deliveryId);
}

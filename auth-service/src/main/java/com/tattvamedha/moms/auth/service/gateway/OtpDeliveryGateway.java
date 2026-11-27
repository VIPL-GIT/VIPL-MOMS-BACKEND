package com.tattvamedha.moms.auth.service.gateway;

import com.tattvamedha.moms.auth.service.gateway.command.OtpDeliveryCommand;

/**
 * Provider-neutral OTP delivery port.
 * Auth Service owns generation, hashing, expiry, attempts and verification.
 * Notification Service owns template rendering and delivery.
 */
public interface OtpDeliveryGateway {
    void send(OtpDeliveryCommand command);
}

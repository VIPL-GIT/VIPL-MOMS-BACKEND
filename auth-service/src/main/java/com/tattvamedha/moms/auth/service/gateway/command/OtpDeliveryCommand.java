package com.tattvamedha.moms.auth.service.gateway.command;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import java.util.UUID;

/** Immutable request for secure OTP delivery through Notification Service. */
public record OtpDeliveryCommand(
        UUID challengeId,
        UUID userId,
        UUID tenantId,
        UUID hospitalId,
        OtpPurpose purpose,
        DeliveryChannel channel,
        String destination,
        String recipientName,
        String otp,
        long validitySeconds,
        String locale) {
}

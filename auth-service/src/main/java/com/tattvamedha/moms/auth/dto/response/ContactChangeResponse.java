package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.ContactChangeMode;
import com.tattvamedha.moms.auth.entity.enums.ContactChangeStatus;
import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import java.time.Instant;
import java.util.UUID;

public record ContactChangeResponse(
        UUID challengeId,
        UUID userId,
        DeliveryChannel channel,
        ContactChangeMode mode,
        ContactChangeStatus status,
        String maskedOldContact,
        String maskedNewContact,
        Instant expiresAt,
        String nextAction,
        String message) { }

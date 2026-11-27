package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import com.tattvamedha.moms.auth.entity.enums.OtpPurpose;
import java.time.Instant;
import java.util.UUID;

/**
 * Result of starting an OTP login.
 *
 * <p>The backend determines the OTP purpose from the persisted account state.
 * The client never supplies a first-login flag.</p>
 */
public record LoginOtpChallengeResponse(
        UUID challengeId,
        Instant expiresAt,
        String destinationMasked,
        DeliveryChannel deliveryChannel,
        OtpPurpose otpPurpose,
        boolean firstLoginSetupRequired,
        String nextStep,
        String setupEndpoint) { }

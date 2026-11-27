package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record OtpChallengeResponse(UUID challengeId, Instant expiresAt, String destinationMasked) { }

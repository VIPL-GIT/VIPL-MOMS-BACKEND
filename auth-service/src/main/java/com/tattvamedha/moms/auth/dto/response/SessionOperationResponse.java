package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;

public record SessionOperationResponse(String operation, int revokedSessionCount,
                                       String message, Instant timestamp) { }

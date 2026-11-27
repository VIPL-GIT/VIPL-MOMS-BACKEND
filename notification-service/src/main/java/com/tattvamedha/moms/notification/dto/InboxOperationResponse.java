package com.tattvamedha.moms.notification.dto;

import java.time.Instant;

public record InboxOperationResponse(String operation, int updatedCount, String message, Instant timestamp) { }

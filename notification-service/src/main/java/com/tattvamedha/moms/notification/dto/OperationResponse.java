package com.tattvamedha.moms.notification.dto;

import java.time.Instant;
import java.util.UUID;

public record OperationResponse(UUID resourceId, String operation, String status, Instant timestamp) {
}

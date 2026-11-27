package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import java.time.Instant;
import java.util.UUID;

public record SecurityEventResponse(UUID id, SecurityEventType type, SecurityEventSeverity severity,
        String description, String ipAddress, Instant occurredAt, String correlationId) { }

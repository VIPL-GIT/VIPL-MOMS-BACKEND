package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import java.util.UUID;

public interface SecurityEventService {
    void record(
            UUID userId,
            SecurityEventType type,
            SecurityEventSeverity severity,
            String description,
            ClientRequestMetadata metadata);
}

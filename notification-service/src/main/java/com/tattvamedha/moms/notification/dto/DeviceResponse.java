package com.tattvamedha.moms.notification.dto;

import java.time.Instant;
import java.util.UUID;

/** A registered device as shown to its owner. The token itself is never returned. */
public record DeviceResponse(UUID id, String app, String platform, String deviceName, String appVersion,
                             String status, Instant lastSeenAt, Instant registeredAt) {
}

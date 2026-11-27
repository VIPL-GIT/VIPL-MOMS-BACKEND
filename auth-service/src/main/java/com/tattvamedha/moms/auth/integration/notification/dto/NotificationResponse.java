package com.tattvamedha.moms.auth.integration.notification.dto;

import java.util.UUID;

/** Minimal response projection; unknown Notification Service fields are ignored by Jackson. */
public record NotificationResponse(UUID id, String idempotencyKey, String status) {
}

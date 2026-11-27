package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.PreferenceRequest;
import com.tattvamedha.moms.notification.dto.PreferenceResponse;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationPreferenceService {
    PreferenceResponse upsertForCurrentUser(PreferenceRequest request);
    List<PreferenceResponse> currentUserPreferences();
    PreferenceResponse upsertForUser(UUID userId, PreferenceRequest request);
    List<PreferenceResponse> preferencesForUser(UUID userId);
    PreferenceDecision evaluate(UUID userId, NotificationType type, NotificationChannel channel,
                                UUID tenantId, UUID hospitalId, NotificationPriority priority,
                                Instant proposedSendTime);

    record PreferenceDecision(boolean allowed, Instant sendAt, String reason) { }
}

package com.tattvamedha.moms.notification.mapper;

import com.tattvamedha.moms.notification.dto.PreferenceResponse;
import com.tattvamedha.moms.notification.entity.NotificationPreference;
import org.springframework.stereotype.Component;

@Component
public class PreferenceMapper {
    public PreferenceResponse toResponse(NotificationPreference preference) {
        return new PreferenceResponse(preference.getId(), preference.getUserId(), preference.getTenantId(),
                preference.getHospitalId(), preference.getNotificationType(), preference.getChannel(),
                preference.isEnabled(), preference.getQuietHoursStart(), preference.getQuietHoursEnd(),
                preference.getTimezone(), preference.getUpdatedAt());
    }
}

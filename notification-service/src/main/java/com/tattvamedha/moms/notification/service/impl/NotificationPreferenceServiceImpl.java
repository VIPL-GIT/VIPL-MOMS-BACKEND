package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.dto.PreferenceRequest;
import com.tattvamedha.moms.notification.dto.PreferenceResponse;
import com.tattvamedha.moms.notification.entity.NotificationPreference;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.mapper.PreferenceMapper;
import com.tattvamedha.moms.notification.repository.NotificationPreferenceRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import com.tattvamedha.moms.notification.service.NotificationPreferenceService;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class NotificationPreferenceServiceImpl implements NotificationPreferenceService {
    private final NotificationPreferenceRepository repository;
    private final PreferenceMapper mapper;
    private final CurrentActorService actorService;
    private final AuditService auditService;

    public NotificationPreferenceServiceImpl(NotificationPreferenceRepository repository,
                                             PreferenceMapper mapper,
                                             CurrentActorService actorService,
                                             AuditService auditService) {
        this.repository = repository;
        this.mapper = mapper;
        this.actorService = actorService;
        this.auditService = auditService;
    }

    @Override
    public PreferenceResponse upsertForCurrentUser(PreferenceRequest request) {
        return upsertForUser(actorService.requiredUserId(), request);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PreferenceResponse> currentUserPreferences() {
        return preferencesForUser(actorService.requiredUserId());
    }

    @Override
    public PreferenceResponse upsertForUser(UUID userId, PreferenceRequest request) {
        actorService.assertScope(request.tenantId(), request.hospitalId());
        validateQuietHours(request);
        validateTimezone(request.timezone());
        NotificationPreference preference = repository.findExact(userId, request.type(), request.channel(),
                        request.tenantId(), request.hospitalId())
                .orElseGet(NotificationPreference::new);
        preference.setUserId(userId);
        preference.setTenantId(request.tenantId());
        preference.setHospitalId(request.hospitalId());
        preference.setNotificationType(request.type());
        preference.setChannel(request.channel());
        preference.setEnabled(request.enabled());
        preference.setQuietHoursStart(request.quietHoursStart());
        preference.setQuietHoursEnd(request.quietHoursEnd());
        preference.setTimezone(request.timezone());
        preference = repository.save(preference);
        auditService.record(null, null, AuditAction.PREFERENCE_UPDATED, actorService.actor(), MDC.get("correlationId"),
                Map.of("preferenceId", preference.getId().toString(), "userId", userId.toString(),
                        "channel", request.channel().name(), "enabled", request.enabled()));
        return mapper.toResponse(preference);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PreferenceResponse> preferencesForUser(UUID userId) {
        return repository.findByUserIdOrderByNotificationTypeAscChannelAsc(userId).stream()
                .filter(p -> actorService.canAccessScope(p.getTenantId(), p.getHospitalId()))
                .map(mapper::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PreferenceDecision evaluate(UUID userId, NotificationType type, NotificationChannel channel,
                                       UUID tenantId, UUID hospitalId, NotificationPriority priority,
                                       Instant proposedSendTime) {
        Instant base = proposedSendTime == null || proposedSendTime.isBefore(Instant.now()) ? Instant.now() : proposedSendTime;
        if (userId == null || type.isMandatory() || priority == NotificationPriority.CRITICAL) {
            return new PreferenceDecision(true, base, "MANDATORY_OR_CRITICAL");
        }
        List<NotificationPreference> candidates = repository.findEffective(userId, type, channel, tenantId, hospitalId);
        if (candidates.isEmpty()) return new PreferenceDecision(true, base, "NO_PREFERENCE_RESTRICTION");
        NotificationPreference preference = candidates.get(0);
        if (!preference.isEnabled()) return new PreferenceDecision(false, base, "CHANNEL_DISABLED_BY_USER");
        if (preference.getQuietHoursStart() == null || preference.getQuietHoursEnd() == null) {
            return new PreferenceDecision(true, base, "ENABLED");
        }

        ZoneId zone = validateTimezone(preference.getTimezone());
        ZonedDateTime local = base.atZone(zone);
        LocalTime now = local.toLocalTime();
        LocalTime start = preference.getQuietHoursStart();
        LocalTime end = preference.getQuietHoursEnd();
        boolean inside = start.equals(end) || (start.isBefore(end)
                ? !now.isBefore(start) && now.isBefore(end)
                : !now.isBefore(start) || now.isBefore(end));
        if (!inside) return new PreferenceDecision(true, base, "OUTSIDE_QUIET_HOURS");

        LocalDate endDate = local.toLocalDate();
        if (start.equals(end) || !start.isBefore(end)) {
            if (!now.isBefore(start)) endDate = endDate.plusDays(1);
        }
        Instant deferred = LocalDateTime.of(endDate, end).atZone(zone).toInstant();
        return new PreferenceDecision(true, deferred, "DEFERRED_FOR_QUIET_HOURS");
    }

    private void validateQuietHours(PreferenceRequest request) {
        if ((request.quietHoursStart() == null) != (request.quietHoursEnd() == null)) {
            throw new NotificationValidationException("INVALID_QUIET_HOURS", "quietHoursStart and quietHoursEnd must be supplied together");
        }
    }

    private ZoneId validateTimezone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (Exception ex) {
            throw new NotificationValidationException("INVALID_TIMEZONE", "Unknown timezone: " + timezone);
        }
    }
}

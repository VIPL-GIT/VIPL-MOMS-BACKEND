package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.NotificationSummaryResponse;
import com.tattvamedha.moms.notification.dto.PageResponse;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.mapper.NotificationMapper;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.repository.NotificationRepository;
import com.tattvamedha.moms.notification.service.NotificationQueryService;
import com.tattvamedha.moms.notification.specification.NotificationSpecifications;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class NotificationQueryServiceImpl implements NotificationQueryService {
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationMapper mapper;
    private final CurrentActorService actorService;

    public NotificationQueryServiceImpl(NotificationRepository notifications,
                                        NotificationDeliveryRepository deliveries,
                                        NotificationMapper mapper,
                                        CurrentActorService actorService) {
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.mapper = mapper;
        this.actorService = actorService;
    }

    @Override
    public NotificationResponse get(UUID id) {
        var notification = notifications.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("We couldn't find this notification."));
        actorService.assertNotificationScope(notification.getTenantId(), notification.getHospitalId());
        return mapper.toResponse(notification, deliveries.findByNotificationIdOrderByCreatedAtAsc(id));
    }

    @Override
    public PageResponse<NotificationSummaryResponse> search(UUID tenantId, UUID hospitalId,
                                                            NotificationType type, NotificationStatus status,
                                                            Instant createdFrom, Instant createdTo,
                                                            String externalReference, int page, int size) {
        tenantId = actorService.effectiveTenantId(tenantId);
        hospitalId = actorService.effectiveHospitalId(hospitalId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 200);
        var pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        var result = notifications.findAll(NotificationSpecifications.filtered(tenantId, hospitalId, type, status,
                createdFrom, createdTo, externalReference), pageable);
        return new PageResponse<>(result.getContent().stream().map(mapper::toSummary).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(),
                result.isFirst(), result.isLast());
    }
}

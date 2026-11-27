package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.DeliveryAttemptResponse;
import com.tattvamedha.moms.notification.repository.DeliveryAttemptRepository;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1/deliveries")
public class DeliveryAttemptController {
    private final NotificationDeliveryRepository deliveries;
    private final DeliveryAttemptRepository attempts;
    private final CurrentActorService actorService;

    public DeliveryAttemptController(NotificationDeliveryRepository deliveries, DeliveryAttemptRepository attempts,
                                     CurrentActorService actorService) {
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.actorService = actorService;
    }

    @GetMapping("/{deliveryId}/attempts")
    @PreAuthorize("hasAuthority('notification.read') or hasAuthority('notification.hospital.read') or hasAuthority('notification.platform.read') or hasAuthority('platform.admin')")
    @Transactional(readOnly = true)
    public List<DeliveryAttemptResponse> attempts(@PathVariable UUID deliveryId) {
        var delivery = deliveries.findById(deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("We couldn't find this delivery record."));
        actorService.assertNotificationScope(delivery.getNotification().getTenantId(), delivery.getNotification().getHospitalId());
        return attempts.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId).stream()
                .map(attempt -> new DeliveryAttemptResponse(attempt.getId(), attempt.getAttemptNumber(),
                        attempt.getProviderName(), attempt.getStatus(), attempt.getStartedAt(), attempt.getCompletedAt(),
                        attempt.getProviderMessageId(), attempt.getResponseCode(), attempt.getErrorMessage(), attempt.getDurationMs()))
                .toList();
    }
}

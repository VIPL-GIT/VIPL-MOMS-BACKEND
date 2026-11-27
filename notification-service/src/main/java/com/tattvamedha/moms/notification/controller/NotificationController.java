package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.CreateNotificationRequest;
import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.NotificationSummaryResponse;
import com.tattvamedha.moms.notification.dto.OperationResponse;
import com.tattvamedha.moms.notification.dto.PageResponse;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.service.NotificationCommandService;
import com.tattvamedha.moms.notification.service.NotificationQueryService;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1/notifications")
public class NotificationController {
    private final NotificationCommandService commandService;
    private final NotificationQueryService queryService;

    public NotificationController(NotificationCommandService commandService, NotificationQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('internal.service') or hasAuthority('notification.send') or hasAuthority('notification.hospital.send') or hasAuthority('notification.delivery.manage') or hasAuthority('platform.admin')")
    public ResponseEntity<NotificationResponse> create(@Valid @RequestBody CreateNotificationRequest request) {
        return ResponseEntity.accepted().body(commandService.create(request));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('notification.read') or hasAuthority('notification.hospital.read') or hasAuthority('notification.platform.read') or hasAuthority('platform.admin')")
    public NotificationResponse get(@PathVariable UUID id) {
        return queryService.get(id);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('notification.read') or hasAuthority('notification.hospital.read') or hasAuthority('notification.platform.read') or hasAuthority('platform.admin')")
    public PageResponse<NotificationSummaryResponse> search(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID hospitalId,
            @RequestParam(required = false) NotificationType type,
            @RequestParam(required = false) NotificationStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdTo,
            @RequestParam(required = false) String externalReference,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queryService.search(tenantId, hospitalId, type, status, createdFrom, createdTo,
                externalReference, page, size);
    }

    @PostMapping("/{id}/retry")
    @PreAuthorize("hasAuthority('notification.retry') or hasAuthority('notification.hospital.retry') or hasAuthority('notification.delivery.manage') or hasAuthority('platform.admin')")
    public ResponseEntity<OperationResponse> retry(@PathVariable UUID id) {
        return ResponseEntity.accepted().body(commandService.retry(id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('notification.cancel') or hasAuthority('notification.delivery.manage') or hasAuthority('platform.admin')")
    public OperationResponse cancel(@PathVariable UUID id) {
        return commandService.cancel(id);
    }
}

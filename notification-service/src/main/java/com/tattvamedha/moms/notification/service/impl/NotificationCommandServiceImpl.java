package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.dto.CreateNotificationRequest;
import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.OperationResponse;
import com.tattvamedha.moms.notification.dto.RecipientRequest;
import com.tattvamedha.moms.notification.entity.Notification;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.NotificationTemplate;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import com.tattvamedha.moms.notification.event.NotificationQueuedEvent;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.mapper.NotificationMapper;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.repository.NotificationRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import com.tattvamedha.moms.notification.service.NotificationCommandService;
import com.tattvamedha.moms.notification.service.NotificationPreferenceService;
import com.tattvamedha.moms.notification.service.NotificationTemplateService;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import com.tattvamedha.moms.notification.util.RecipientNormalizer;
import com.tattvamedha.moms.notification.util.TemplateRenderer;
import com.tattvamedha.moms.notification.util.SensitivePayloadPolicy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class NotificationCommandServiceImpl implements NotificationCommandService {
    private static final Logger log = LoggerFactory.getLogger(NotificationCommandServiceImpl.class);
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationTemplateService templates;
    private final NotificationPreferenceService preferences;
    private final RecipientNormalizer normalizer;
    private final TemplateRenderer renderer;
    private final NotificationMapper mapper;
    private final NotificationProperties properties;
    private final CurrentActorService actorService;
    private final AuditService auditService;
    private final NotificationAggregateService aggregateService;
    private final ApplicationEventPublisher eventPublisher;
    private final SensitivePayloadPolicy sensitivePayloadPolicy;
    @org.springframework.beans.factory.annotation.Autowired
    private com.tattvamedha.moms.notification.reminder.ReminderPlanner reminderPlanner;
    @org.springframework.beans.factory.annotation.Autowired
    private com.tattvamedha.moms.notification.reminder.PatientRecipientResolver patientRecipients;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.notification.reminder.StaffRecipientResolver staffRecipients;

    public NotificationCommandServiceImpl(NotificationRepository notifications,
                                          NotificationDeliveryRepository deliveries,
                                          NotificationTemplateService templates,
                                          NotificationPreferenceService preferences,
                                          RecipientNormalizer normalizer,
                                          TemplateRenderer renderer,
                                          NotificationMapper mapper,
                                          NotificationProperties properties,
                                          CurrentActorService actorService,
                                          AuditService auditService,
                                          NotificationAggregateService aggregateService,
                                          ApplicationEventPublisher eventPublisher,
                                          SensitivePayloadPolicy sensitivePayloadPolicy) {
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.templates = templates;
        this.preferences = preferences;
        this.normalizer = normalizer;
        this.renderer = renderer;
        this.mapper = mapper;
        this.properties = properties;
        this.actorService = actorService;
        this.auditService = auditService;
        this.aggregateService = aggregateService;
        this.eventPublisher = eventPublisher;
        this.sensitivePayloadPolicy = sensitivePayloadPolicy;
    }

    @Override
    public NotificationResponse create(CreateNotificationRequest request) {
        actorService.assertWriteScope(request.tenantId(), request.hospitalId());
        Optional<Notification> existing = request.tenantId() == null
                ? notifications.findByTenantIdIsNullAndIdempotencyKey(request.idempotencyKey().trim())
                : notifications.findByTenantIdAndIdempotencyKey(request.tenantId(), request.idempotencyKey().trim());
        if (existing.isPresent()) {
            log.info("Returning idempotent notification id={} key={}", existing.get().getId(), request.idempotencyKey());
            return mapper.toResponse(existing.get(), deliveries.findByNotificationIdOrderByCreatedAtAsc(existing.get().getId()));
        }
        if (request.bypassPreferences() && !actorService.hasAuthority("notification.preference.bypass")
                && !actorService.hasAuthority("platform.admin")) {
            throw new NotificationValidationException("PREFERENCE_BYPASS_FORBIDDEN", "Missing notification.preference.bypass authority");
        }

        Instant proposedSendTime = request.scheduledAt() == null || request.scheduledAt().isBefore(Instant.now())
                ? Instant.now() : request.scheduledAt();
        Notification notification = new Notification();
        notification.setIdempotencyKey(request.idempotencyKey().trim());
        notification.setTenantId(request.tenantId());
        notification.setHospitalId(request.hospitalId());
        notification.setExternalReference(request.externalReference());
        notification.setNotificationType(request.type());
        notification.setPriority(request.priority() == null ? NotificationPriority.NORMAL : request.priority());
        notification.setStatus(NotificationStatus.QUEUED);
        notification.setScheduledAt(proposedSendTime);
        notification.setRequestedBy(actorService.actor());
        notification.setCorrelationId(MDC.get("correlationId"));
        notification.setCommonVariables(request.commonVariables());
        notification.setMetadata(request.metadata());
        notification = notifications.save(notification);

        List<NotificationDelivery> createdDeliveries = new ArrayList<>();
        for (RecipientRequest recipient : withStaffRecipients(request, withPatientAppRecipients(request))) {
            createdDeliveries.add(createDelivery(notification, request, recipient, proposedSendTime));
        }
        if (createdDeliveries.isEmpty()) {
            // Patient without mobile/e-mail and without a linked app account: nothing to deliver to, not an error.
            notification.setStatus(NotificationStatus.CANCELLED);
            notifications.save(notification);
            log.info("Notification has no reachable recipient id={} type={}", notification.getId(), request.type());
            return mapper.toResponse(notification, createdDeliveries);
        }
        createdDeliveries = deliveries.saveAll(createdDeliveries);
        NotificationStatus aggregateStatus = aggregateService.recompute(notification.getId());
        notification.setStatus(aggregateStatus);

        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("type", request.type().name());
        audit.put("recipientCount", createdDeliveries.size());
        audit.put("channels", createdDeliveries.stream().map(d -> d.getChannel().name()).distinct().toList());
        auditService.record(notification.getId(), null, AuditAction.CREATED, actorService.actor(), notification.getCorrelationId(), audit);

        List<UUID> queuedIds = createdDeliveries.stream()
                .filter(delivery -> delivery.getStatus() == DeliveryStatus.QUEUED)
                .map(NotificationDelivery::getId).toList();
        if (!queuedIds.isEmpty()) eventPublisher.publishEvent(new NotificationQueuedEvent(notification.getId(), queuedIds));
        followUps(request);
        return mapper.toResponse(notification, createdDeliveries);
    }

    /** PUSH and IN_APP to every MOMS Patient account linked to the patient named in the metadata. */
    private List<RecipientRequest> withPatientAppRecipients(CreateNotificationRequest request) {
        List<RecipientRequest> all = new ArrayList<>(request.recipients());
        Object patient = request.metadata() == null ? null : request.metadata().get("patientId");
        if (patient == null || patientRecipients == null) return all;
        UUID patientId;
        try {
            patientId = UUID.fromString(String.valueOf(patient));
        } catch (IllegalArgumentException e) {
            return all;
        }
        for (UUID userId : patientRecipients.appAccounts(request.tenantId(), patientId)) {
            for (var channel : reminderPlanner.appChannels(request)) {
                boolean explicit = all.stream().anyMatch(r -> channel == r.channel() && userId.equals(r.userId()));
                if (!explicit) all.add(new RecipientRequest(userId, channel, userId.toString(), null, null, null));
            }
        }
        return all;
    }

    /**
     * PUSH and IN_APP to staff named in the metadata ({@code staffIds}) and/or holding {@code audienceAuthority} at the
     * notification's hospital. Used for doctor, nurse, lab, radiology, pharmacy and approval alerts.
     */
    List<RecipientRequest> withStaffRecipients(CreateNotificationRequest request, List<RecipientRequest> all) {
        if (staffRecipients == null || request.metadata() == null) return all;
        Object authority = request.metadata().get("audienceAuthority");
        List<UUID> staffIds = new ArrayList<>();
        if (request.metadata().get("staffIds") instanceof java.util.Collection<?> ids) {
            for (Object id : ids) {
                try {
                    staffIds.add(UUID.fromString(String.valueOf(id)));
                } catch (IllegalArgumentException ignored) {
                    // not a staff ID: skip it
                }
            }
        }
        if (staffIds.isEmpty() && authority == null) return all;
        List<RecipientRequest> out = new ArrayList<>(all);
        for (UUID userId : staffRecipients.users(request.tenantId(), request.hospitalId(), staffIds,
                authority == null ? null : String.valueOf(authority))) {
            for (var channel : List.of(com.tattvamedha.moms.notification.entity.enums.NotificationChannel.PUSH,
                    com.tattvamedha.moms.notification.entity.enums.NotificationChannel.IN_APP)) {
                boolean present = out.stream().anyMatch(r -> channel == r.channel() && userId.equals(r.userId()));
                if (!present) out.add(new RecipientRequest(userId, channel, userId.toString(), null, null, null));
            }
        }
        return out;
    }

    /** Reminder scheduling for confirmed appointments; cancelling them when the appointment is cancelled or moved. */
    private void followUps(CreateNotificationRequest request) {
        if (reminderPlanner == null) return;
        if (request.type() == com.tattvamedha.moms.notification.entity.enums.NotificationType.APPOINTMENT_CANCELLED) {
            cancelReminders(request.externalReference());
        }
        if (request.metadata() != null && request.metadata().get("rescheduledFrom") != null) {
            cancelReminders("Appointment:" + request.metadata().get("rescheduledFrom"));
        }
        for (CreateNotificationRequest reminder : reminderPlanner.remindersFor(request)) {
            try {
                create(reminder);
            } catch (RuntimeException e) {
                // A reminder problem must never undo the confirmation itself.
                log.warn("Reminder not scheduled key={} cause={}", reminder.idempotencyKey(), e.getMessage());
            }
        }
    }

    private void cancelReminders(String externalReference) {
        if (externalReference == null) return;
        var pending = notifications.findByExternalReferenceAndNotificationTypeAndStatusIn(externalReference,
                com.tattvamedha.moms.notification.entity.enums.NotificationType.APPOINTMENT_REMINDER,
                java.util.EnumSet.of(NotificationStatus.QUEUED, NotificationStatus.PARTIALLY_SENT));
        for (Notification n : pending) {
            List<NotificationDelivery> items = deliveries.findByNotificationIdOrderByCreatedAtAsc(n.getId());
            for (NotificationDelivery item : items) {
                if (item.getStatus() == DeliveryStatus.QUEUED || item.getStatus() == DeliveryStatus.RETRY_SCHEDULED) {
                    item.setStatus(DeliveryStatus.CANCELLED);
                    item.setFailureCode("APPOINTMENT_CHANGED");
                    item.setFailureMessage("Appointment was cancelled or rescheduled");
                    item.setNextAttemptAt(null);
                }
            }
            deliveries.saveAll(items);
            n.setStatus(NotificationStatus.CANCELLED);
            notifications.save(n);
            log.info("Reminder cancelled notificationId={} externalReference={}", n.getId(), externalReference);
        }
    }

    private NotificationDelivery createDelivery(Notification notification, CreateNotificationRequest request,
                                                 RecipientRequest recipient, Instant proposedSendTime) {
        boolean userAddressed = recipient.channel() == com.tattvamedha.moms.notification.entity.enums.NotificationChannel.IN_APP
                || recipient.channel() == com.tattvamedha.moms.notification.entity.enums.NotificationChannel.PUSH;
        if (userAddressed && recipient.userId() == null) {
            throw new NotificationValidationException(recipient.channel() + "_USER_REQUIRED",
                    recipient.channel() + " requires recipient user ID");
        }
        String effectiveDestination = userAddressed ? recipient.userId().toString() : recipient.destination();
        String normalized = normalizer.normalize(recipient.channel(), effectiveDestination);
        var decision = request.bypassPreferences()
                ? new NotificationPreferenceService.PreferenceDecision(true, proposedSendTime, "AUTHORIZED_BYPASS")
                : preferences.evaluate(recipient.userId(), request.type(), recipient.channel(), request.tenantId(),
                        request.hospitalId(), notification.getPriority(), proposedSendTime);

        NotificationDelivery delivery = new NotificationDelivery();
        delivery.setNotification(notification);
        delivery.setRecipientUserId(recipient.userId());
        delivery.setChannel(recipient.channel());
        delivery.setDestination(effectiveDestination.trim());
        delivery.setNormalizedDestination(normalized);
        delivery.setLocale(recipient.locale() == null || recipient.locale().isBlank()
                ? (request.locale() == null || request.locale().isBlank() ? properties.getDefaultLocale() : request.locale())
                : recipient.locale());
        delivery.setMaxAttempts(properties.getRetry().getMaxAttempts());
        delivery.setAttemptCount(0);
        delivery.setNextAttemptAt(decision.sendAt());
        delivery.setMetadata(recipient.metadata());

        Map<String, Object> variables = new LinkedHashMap<>();
        if (request.commonVariables() != null) variables.putAll(request.commonVariables());
        if (recipient.variables() != null) variables.putAll(recipient.variables());
        variables.putIfAbsent("notificationId", notification.getId().toString());
        if (request.hospitalId() != null) variables.putIfAbsent("hospitalId", request.hospitalId().toString());
        if (request.externalReference() != null) variables.putIfAbsent("externalReference", request.externalReference());
        delivery.setVariables(variables);

        if (!decision.allowed()) {
            delivery.setStatus(DeliveryStatus.CANCELLED);
            delivery.setFailureCode("PREFERENCE_DISABLED");
            delivery.setFailureMessage(decision.reason());
            delivery.setBody("Notification suppressed by recipient preference");
            delivery.setContentType(TemplateContentType.TEXT);
            return delivery;
        }

        NotificationTemplate template = templates.resolve(request.templateCode(), request.type(), recipient.channel(),
                delivery.getLocale(), request.tenantId(), request.hospitalId());
        delivery.setTemplate(template);
        // Push text is visible on lock screens: render it with non-clinical variables only.
        Map<String, Object> renderVariables = recipient.channel() == com.tattvamedha.moms.notification.entity.enums.NotificationChannel.PUSH
                ? com.tattvamedha.moms.notification.util.PushPayloadPolicy.filter(variables) : variables;
        delivery.setSubject(renderer.render(template.getSubjectTemplate(), renderVariables, TemplateContentType.TEXT));
        delivery.setBody(renderer.render(template.getBodyTemplate(), renderVariables, template.getContentType()));
        delivery.setContentType(template.getContentType());
        delivery.setProviderTemplateId(template.getProviderTemplateId());
        delivery.setStatus(DeliveryStatus.QUEUED);
        return delivery;
    }

    @Override
    public OperationResponse retry(UUID notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("We couldn't find this notification."));
        actorService.assertNotificationScope(notification.getTenantId(), notification.getHospitalId());
        if (notification.getStatus() == NotificationStatus.CANCELLED) {
            throw new NotificationValidationException("NOTIFICATION_CANCELLED", "Cancelled notifications cannot be retried");
        }
        List<NotificationDelivery> items = deliveries.findByNotificationIdOrderByCreatedAtAsc(notificationId);
        List<UUID> retried = new ArrayList<>();
        for (NotificationDelivery item : items) {
            if (item.getStatus() == DeliveryStatus.FAILED) {
                item.setStatus(DeliveryStatus.QUEUED);
                item.setAttemptCount(0);
                item.setMaxAttempts(properties.getRetry().getMaxAttempts());
                item.setNextAttemptAt(Instant.now());
                item.setFailedAt(null);
                item.setFailureCode(null);
                item.setFailureMessage(null);
                retried.add(item.getId());
            }
        }
        if (retried.isEmpty()) throw new NotificationValidationException("NO_FAILED_DELIVERIES", "Notification has no failed deliveries to retry");
        deliveries.saveAll(items);
        notification.setStatus(NotificationStatus.QUEUED);
        notifications.save(notification);
        eventPublisher.publishEvent(new NotificationQueuedEvent(notificationId, retried));
        return new OperationResponse(notificationId, "RETRY", "QUEUED", Instant.now());
    }

    @Override
    public OperationResponse cancel(UUID notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("We couldn't find this notification."));
        actorService.assertNotificationScope(notification.getTenantId(), notification.getHospitalId());
        List<NotificationDelivery> items = deliveries.findByNotificationIdOrderByCreatedAtAsc(notificationId);
        for (NotificationDelivery item : items) {
            if (item.getStatus() == DeliveryStatus.QUEUED || item.getStatus() == DeliveryStatus.RETRY_SCHEDULED) {
                item.setStatus(DeliveryStatus.CANCELLED);
                item.setFailureCode("CANCELLED_BY_USER");
                item.setFailureMessage("Notification cancelled before provider submission");
                item.setNextAttemptAt(null);
                sensitivePayloadPolicy.redactAfterProviderSubmission(item);
            }
        }
        deliveries.saveAll(items);
        notification.setStatus(NotificationStatus.CANCELLED);
        notifications.save(notification);
        auditService.record(notificationId, null, AuditAction.CANCELLED, actorService.actor(), MDC.get("correlationId"), Map.of());
        return new OperationResponse(notificationId, "CANCEL", "CANCELLED", Instant.now());
    }
}

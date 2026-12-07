package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.DeliveryAttempt;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.AttemptStatus;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.ProviderUnavailableException;
import com.tattvamedha.moms.notification.provider.ProviderRegistry;
import com.tattvamedha.moms.notification.provider.ProviderSendRequest;
import com.tattvamedha.moms.notification.repository.DeliveryAttemptRepository;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import com.tattvamedha.moms.notification.service.DeliveryDispatcher;
import com.tattvamedha.moms.notification.util.LocalCodeLog;
import com.tattvamedha.moms.notification.util.SensitivePayloadPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryDispatcherImpl implements DeliveryDispatcher {
    private static final Logger log = LoggerFactory.getLogger(DeliveryDispatcherImpl.class);
    /** Retrying cannot help: push not configured, or the recipient has no device that can receive it. */
    private static final Set<String> NON_RETRYABLE = Set.of("PUSH_NOT_CONFIGURED", "NO_ACTIVE_DEVICES", "NO_DELIVERABLE_DEVICES");
    private static final Set<DeliveryStatus> TERMINAL = Set.of(DeliveryStatus.SENT, DeliveryStatus.DELIVERED,
            DeliveryStatus.READ, DeliveryStatus.FAILED, DeliveryStatus.CANCELLED);

    private final NotificationDeliveryRepository deliveries;
    private final DeliveryAttemptRepository attempts;
    private final ProviderRegistry providerRegistry;
    private final NotificationProperties properties;
    private final NotificationAggregateService aggregateService;
    private final AuditService auditService;
    private final SensitivePayloadPolicy sensitivePayloadPolicy;
    private final LocalCodeLog localCodeLog;

    public DeliveryDispatcherImpl(NotificationDeliveryRepository deliveries,
                                  DeliveryAttemptRepository attempts,
                                  ProviderRegistry providerRegistry,
                                  NotificationProperties properties,
                                  NotificationAggregateService aggregateService,
                                  AuditService auditService,
                                  SensitivePayloadPolicy sensitivePayloadPolicy,
                                  LocalCodeLog localCodeLog) {
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.providerRegistry = providerRegistry;
        this.properties = properties;
        this.aggregateService = aggregateService;
        this.auditService = auditService;
        this.sensitivePayloadPolicy = sensitivePayloadPolicy;
        this.localCodeLog = localCodeLog;
    }

    @Override
    @Transactional
    public void dispatch(UUID deliveryId) {
        NotificationDelivery delivery = deliveries.findByIdForUpdate(deliveryId).orElse(null);
        if (delivery == null || TERMINAL.contains(delivery.getStatus())) return;
        Instant now = Instant.now();
        if (delivery.getNextAttemptAt() != null && delivery.getNextAttemptAt().isAfter(now)) return;

        if (delivery.getChannel() == NotificationChannel.IN_APP) {
            delivery.setStatus(DeliveryStatus.DELIVERED);
            delivery.setProviderName("MOMS_IN_APP");
            delivery.setSentAt(now);
            delivery.setDeliveredAt(now);
            delivery.setNextAttemptAt(null);
            deliveries.save(delivery);
            auditService.record(delivery.getNotification().getId(), delivery.getId(), AuditAction.SENT,
                    "system", delivery.getNotification().getCorrelationId(), Map.of("provider", "MOMS_IN_APP"));
            aggregateService.recompute(delivery.getNotification().getId());
            return;
        }

        var provider = providerRegistry.providerFor(delivery.getChannel());
        delivery.setStatus(DeliveryStatus.PROCESSING);
        delivery.setAttemptCount(delivery.getAttemptCount() + 1);
        delivery.setProviderName(provider.providerName());
        deliveries.save(delivery);

        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setDelivery(delivery);
        attempt.setAttemptNumber(delivery.getAttemptCount());
        attempt.setProviderName(provider.providerName());
        attempt.setStatus(AttemptStatus.STARTED);
        attempt.setStartedAt(now);
        attempt = attempts.save(attempt);

        // Local development only (moms.notification.dev-log-codes): the code is logged even if the provider then fails.
        localCodeLog.record(delivery);
        try {
            var request = new ProviderSendRequest(delivery.getId(), delivery.getChannel(),
                    delivery.getNormalizedDestination(), delivery.getSubject(), delivery.getBody(),
                    delivery.getContentType(), delivery.getProviderTemplateId(), delivery.getVariables(),
                    providerMetadata(delivery), delivery.getNotification().getCorrelationId(), delivery.getRecipientUserId(),
                    delivery.getNotification().getTenantId(), delivery.getNotification().getHospitalId(),
                    delivery.getNotification().getId(), delivery.getNotification().getNotificationType().name(),
                    delivery.getNotification().getPriority().name());
            var result = provider.send(request);
            Instant completed = Instant.now();
            delivery.setStatus(DeliveryStatus.SENT);
            delivery.setProviderName(result.providerName());
            delivery.setProviderMessageId(result.providerMessageId());
            delivery.setSentAt(completed);
            delivery.setNextAttemptAt(null);
            delivery.setFailureCode(null);
            delivery.setFailureMessage(null);
            sensitivePayloadPolicy.redactAfterProviderSubmission(delivery);

            attempt.setStatus(AttemptStatus.SUCCEEDED);
            attempt.setCompletedAt(completed);
            attempt.setDurationMs(Duration.between(now, completed).toMillis());
            attempt.setProviderMessageId(result.providerMessageId());
            attempt.setResponseCode(result.responseCode());
            attempts.save(attempt);
            deliveries.save(delivery);

            auditService.record(delivery.getNotification().getId(), delivery.getId(), AuditAction.SENT,
                    "system", delivery.getNotification().getCorrelationId(),
                    Map.of("provider", result.providerName(), "attempt", delivery.getAttemptCount()));
            log.info("Notification delivery sent deliveryId={} channel={} provider={} attempt={}",
                    delivery.getId(), delivery.getChannel(), result.providerName(), delivery.getAttemptCount());
        } catch (Exception ex) {
            handleFailure(delivery, attempt, now, ex);
        }
        aggregateService.recompute(delivery.getNotification().getId());
    }

    private void handleFailure(NotificationDelivery delivery, DeliveryAttempt attempt, Instant startedAt, Exception ex) {
        Instant completed = Instant.now();
        String code = ex instanceof ProviderUnavailableException providerException
                ? providerException.getCode() : "PROVIDER_SEND_FAILED";
        String message = ex.getMessage() == null ? "Provider delivery failed" : ex.getMessage();
        if (message.length() > 1000) message = message.substring(0, 1000);

        attempt.setStatus(AttemptStatus.FAILED);
        attempt.setCompletedAt(completed);
        attempt.setDurationMs(Duration.between(startedAt, completed).toMillis());
        attempt.setErrorMessage(message);
        attempt.setResponseCode(code);
        attempts.save(attempt);

        delivery.setFailureCode(code);
        delivery.setFailureMessage(message);
        boolean retryable = !(ex instanceof ProviderUnavailableException p && NON_RETRYABLE.contains(p.getCode()));
        if (retryable && delivery.getAttemptCount() < delivery.getMaxAttempts()) {
            delivery.setStatus(DeliveryStatus.RETRY_SCHEDULED);
            delivery.setNextAttemptAt(completed.plus(retryDelay(delivery.getAttemptCount())));
            auditService.record(delivery.getNotification().getId(), delivery.getId(), AuditAction.RETRY_SCHEDULED,
                    "system", delivery.getNotification().getCorrelationId(),
                    Map.of("attempt", delivery.getAttemptCount(), "nextAttemptAt", delivery.getNextAttemptAt().toString(), "code", code));
        } else {
            delivery.setStatus(DeliveryStatus.FAILED);
            sensitivePayloadPolicy.redactAfterProviderSubmission(delivery);
            delivery.setFailedAt(completed);
            delivery.setNextAttemptAt(null);
            auditService.record(delivery.getNotification().getId(), delivery.getId(), AuditAction.FAILED,
                    "system", delivery.getNotification().getCorrelationId(),
                    Map.of("attempt", delivery.getAttemptCount(), "code", code));
        }
        deliveries.save(delivery);
        log.warn("Notification delivery failed deliveryId={} channel={} attempt={} status={} code={}",
                delivery.getId(), delivery.getChannel(), delivery.getAttemptCount(), delivery.getStatus(), code);
    }

    /**
     * Push needs the notification's deep link; nothing else of the notification metadata (patient ID, appointment
     * time) is handed to any provider, so SMS/e-mail vendors never receive it.
     */
    private static Map<String, Object> providerMetadata(NotificationDelivery delivery) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (delivery.getMetadata() != null) m.putAll(delivery.getMetadata());
        Map<String, Object> notificationMetadata = delivery.getNotification().getMetadata();
        if (delivery.getChannel() == NotificationChannel.PUSH && notificationMetadata != null
                && notificationMetadata.get("deepLink") != null) {
            m.putIfAbsent("deepLink", notificationMetadata.get("deepLink"));
        }
        return m;
    }

    private Duration retryDelay(int completedAttempts) {
        long initialMillis = properties.getRetry().getInitialDelay().toMillis();
        double calculated = initialMillis * Math.pow(properties.getRetry().getMultiplier(), Math.max(0, completedAttempts - 1));
        long bounded = Math.min((long) calculated, properties.getRetry().getMaxDelay().toMillis());
        return Duration.ofMillis(Math.max(1000, bounded));
    }
}

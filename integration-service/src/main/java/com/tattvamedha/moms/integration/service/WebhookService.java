package com.tattvamedha.moms.integration.service;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.integration.dto.response.WebhookDeliveryResponse;
import com.tattvamedha.moms.integration.entity.WebhookDelivery;
import com.tattvamedha.moms.integration.entity.WebhookSubscription;
import com.tattvamedha.moms.integration.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.mapper.WebhookDeliveryMapper;
import com.tattvamedha.moms.integration.repository.WebhookDeliveryRepository;
import com.tattvamedha.moms.integration.repository.WebhookSubscriptionRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Outbound webhooks: events are fanned out to matching subscriptions, signed with HMAC-SHA256
 * (header {@code X-MOMS-Signature: sha256=<hex>} over {@code timestamp.body}), and retried with backoff.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private static final int MAX_ATTEMPTS = 8;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final WebhookSubscriptionRepository subscriptions;
    private final WebhookDeliveryRepository deliveries;
    private final WebhookDeliveryMapper deliveryMapper;
    private final SecretCipher cipher;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final JsonMapper json;

    public record SubscriptionRequest(@NotBlank @Size(max = 150) String name,
                                      @NotBlank @Pattern(regexp = "^https://.+", message = "Webhook targets must use HTTPS") @Size(max = 500) String targetUrl,
                                      @NotBlank @Size(max = 1000) String eventTypes) {
    }

    /** Returned once at creation; the plain secret is never retrievable again. */
    public record SubscriptionCreated(UUID id, String name, String targetUrl, String eventTypes, String signingSecret) {
    }

    public record SubscriptionView(UUID id, String name, String targetUrl, String eventTypes, IntegrationStatus status) {
    }

    public record PublishEventRequest(@NotNull UUID eventId, @NotBlank @Size(max = 100) String eventType, @NotNull Map<String, Object> payload) {
    }

    @Transactional
    public SubscriptionCreated subscribe(SubscriptionRequest r) {
        Scope scope = scopes.hospitalScope();
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        String secret = HexFormat.of().formatHex(raw);
        WebhookSubscription s = new WebhookSubscription();
        s.setTenantId(scope.tenantId());
        s.setHospitalId(scope.hospitalId());
        s.setName(r.name());
        s.setTargetUrl(r.targetUrl());
        s.setEventTypes(r.eventTypes().replace(" ", ""));
        s.setSecretCiphertext(cipher.encrypt(secret));
        s.setStatus(IntegrationStatus.ACTIVE);
        subscriptions.save(s);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.SECURITY, "WEBHOOK_SUBSCRIBED", "WebhookSubscription", s.getId(), null, r.targetUrl());
        return new SubscriptionCreated(s.getId(), s.getName(), s.getTargetUrl(), s.getEventTypes(), secret);
    }

    @Transactional(readOnly = true)
    public java.util.List<SubscriptionView> subscriptions() {
        Scope scope = scopes.hospitalScope();
        return subscriptions.findAll(Specs.<WebhookSubscription>all(Specs.hospital(scope.tenantId(), scope.hospitalId()))).stream()
                .map(s -> new SubscriptionView(s.getId(), s.getName(), s.getTargetUrl(), s.getEventTypes(), s.getStatus())).toList();
    }

    @Transactional
    public void deactivate(UUID id) {
        Scope scope = scopes.hospitalScope();
        WebhookSubscription s = subscriptions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Webhook subscription"));
        s.setStatus(IntegrationStatus.INACTIVE);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.SECURITY, "WEBHOOK_DEACTIVATED", "WebhookSubscription", s.getId(), null, null);
    }

    /** Fan-out of a business event to every active subscription that lists the event type (or "*"). */
    @Transactional
    public int publish(PublishEventRequest e) {
        Scope scope = scopes.hospitalScope();
        String body = json.writeValueAsString(Map.of("eventId", e.eventId(), "eventType", e.eventType(), "occurredAt", Instant.now(),
                "tenantId", scope.tenantId(), "hospitalId", scope.hospitalId(), "data", e.payload()));
        if (body.length() > 200_000) {
            throw new BusinessRuleException("PAYLOAD_TOO_LARGE", "Webhook payload exceeds 200 KB.");
        }
        int queued = 0;
        for (WebhookSubscription s : subscriptions.findAll(Specs.<WebhookSubscription>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("status", IntegrationStatus.ACTIVE)))) {
            Set<String> types = Set.copyOf(Arrays.asList(s.getEventTypes().split(",")));
            if (!types.contains("*") && !types.contains(e.eventType())) {
                continue;
            }
            WebhookDelivery d = new WebhookDelivery();
            d.setTenantId(scope.tenantId());
            d.setHospitalId(scope.hospitalId());
            d.setSubscription(s);
            d.setEventId(e.eventId());
            d.setEventType(e.eventType());
            d.setPayload(body);
            d.setStatus(DeliveryStatus.PENDING);
            d.setAttempts(0);
            d.setNextAttemptAt(Instant.now());
            deliveries.save(d);
            queued++;
        }
        return queued;
    }

    @Scheduled(fixedDelayString = "${moms.integration.webhook-poll-ms:5000}", initialDelay = 15000)
    @Transactional
    public void dispatchDue() {
        for (WebhookDelivery d : deliveries.lockDue()) {
            deliver(d);
        }
    }

    void deliver(WebhookDelivery d) {
        WebhookSubscription s = d.getSubscription();
        String ts = String.valueOf(Instant.now().getEpochSecond());
        d.setAttempts(d.getAttempts() + 1);
        try {
            String signature = "sha256=" + hmac(cipher.decrypt(s.getSecretCiphertext()), ts + "." + d.getPayload());
            HttpRequest req = HttpRequest.newBuilder(URI.create(s.getTargetUrl()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-MOMS-Event", d.getEventType())
                    .header("X-MOMS-Delivery", d.getId().toString())
                    .header("X-MOMS-Timestamp", ts)
                    .header("X-MOMS-Signature", signature)
                    .POST(HttpRequest.BodyPublishers.ofString(d.getPayload(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> res = HTTP.send(req, HttpResponse.BodyHandlers.discarding());
            d.setLastResponseCode(res.statusCode());
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                d.setStatus(DeliveryStatus.DELIVERED);
                d.setDeliveredAt(Instant.now());
                d.setLastError(null);
                return;
            }
            failed(d, "HTTP " + res.statusCode());
        } catch (Exception ex) {
            failed(d, ex.getClass().getSimpleName());
        }
    }

    private void failed(WebhookDelivery d, String error) {
        d.setLastError(error);
        if (d.getAttempts() >= MAX_ATTEMPTS) {
            d.setStatus(DeliveryStatus.DEAD);
            log.error("Webhook dead-lettered deliveryId={} target={} attempts={}", d.getId(), d.getSubscription().getTargetUrl(), d.getAttempts());
        } else {
            d.setNextAttemptAt(Instant.now().plusSeconds(Math.min(3600, 10L << Math.min(d.getAttempts(), 9))));
            log.warn("Webhook delivery failed deliveryId={} attempt={} error={}", d.getId(), d.getAttempts(), error);
        }
    }

    static String hmac(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    @Transactional(readOnly = true)
    public PageResponse<WebhookDeliveryResponse> deliveries(DeliveryStatus status, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<WebhookDelivery>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status));
        return PageResponse.of(deliveries.findAll(spec, PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt"), "createdAt,desc")),
                deliveryMapper::toResponse);
    }
}

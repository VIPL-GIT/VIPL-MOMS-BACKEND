package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.OperationResponse;
import com.tattvamedha.moms.notification.dto.ProviderStatusWebhookRequest;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.service.ProviderWebhookService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1/provider-webhooks")
public class ProviderWebhookController {
    private final ProviderWebhookService service;

    public ProviderWebhookController(ProviderWebhookService service) { this.service = service; }

    @PostMapping("/{channel}/{provider}/status")
    public OperationResponse updateStatus(@PathVariable NotificationChannel channel,
                                          @PathVariable String provider,
                                          @RequestHeader("X-Provider-Webhook-Token") String token,
                                          @Valid @RequestBody ProviderStatusWebhookRequest request) {
        return service.update(channel, provider, token, request);
    }
}

package com.tattvamedha.moms.integration.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.integration.dto.response.WebhookDeliveryResponse;
import com.tattvamedha.moms.integration.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.integration.service.FhirService;
import com.tattvamedha.moms.integration.service.WebhookService;
import com.tattvamedha.moms.integration.service.WebhookService.PublishEventRequest;
import com.tattvamedha.moms.integration.service.WebhookService.SubscriptionCreated;
import com.tattvamedha.moms.integration.service.WebhookService.SubscriptionRequest;
import com.tattvamedha.moms.integration.service.WebhookService.SubscriptionView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations")
@Tag(name = "Integrations")
@RequiredArgsConstructor
public class IntegrationController {

    private final WebhookService webhooks;
    private final FhirService fhir;

    @PostMapping("/webhooks")
    @Operation(summary = "Create a webhook subscription; the signing secret is shown only once")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ResponseEntity<ApiResponse<SubscriptionCreated>> subscribe(@Valid @RequestBody SubscriptionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("WEBHOOK_CREATED",
                "Webhook created. Store the signing secret now; it will not be shown again.", webhooks.subscribe(request)));
    }

    @GetMapping("/webhooks")
    @PreAuthorize("hasAuthority('integration.read')")
    public ApiResponse<List<SubscriptionView>> subscriptions() {
        return ApiResponse.ok(webhooks.subscriptions());
    }

    /** Same as deactivate: webhook subscriptions keep their delivery history. */
    @DeleteMapping("/webhooks/{id}")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        webhooks.deactivate(id);
        return ApiResponse.ok("WEBHOOK_DEACTIVATED", "Webhook deactivated", null);
    }

    @PostMapping("/webhooks/{id}/deactivate")
    @PreAuthorize("hasAuthority('integration.manage')")
    public ApiResponse<Void> deactivate(@PathVariable UUID id) {
        webhooks.deactivate(id);
        return ApiResponse.ok("WEBHOOK_DEACTIVATED", "Webhook deactivated", null);
    }

    @GetMapping("/webhook-deliveries")
    @PreAuthorize("hasAuthority('integration.read')")
    public ApiResponse<PageResponse<WebhookDeliveryResponse>> deliveries(@RequestParam(required = false) DeliveryStatus status,
                                                                         @RequestParam(defaultValue = "0") int page,
                                                                         @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(webhooks.deliveries(status, page, size));
    }

    @PostMapping("/internal/events")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Integer> publish(@Valid @RequestBody PublishEventRequest request) {
        return ApiResponse.ok("EVENT_QUEUED", "Event queued for webhook delivery", webhooks.publish(request));
    }

    @GetMapping(value = "/fhir/Patient/{patientId}", produces = {"application/fhir+json", "application/json"})
    @Operation(summary = "FHIR R4 Patient resource (interoperability groundwork; not ABDM-certified)")
    @PreAuthorize("hasAuthority('integration.fhir.read')")
    public Map<String, Object> fhirPatient(@PathVariable UUID patientId) {
        return fhir.patient(patientId);
    }
}

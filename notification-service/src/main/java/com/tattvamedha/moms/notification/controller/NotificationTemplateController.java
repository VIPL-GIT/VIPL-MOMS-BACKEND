package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.CreateTemplateRequest;
import com.tattvamedha.moms.notification.dto.TemplateResponse;
import com.tattvamedha.moms.notification.dto.UpdateTemplateRequest;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.service.NotificationTemplateService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1/templates")
public class NotificationTemplateController {
    private final NotificationTemplateService service;

    public NotificationTemplateController(NotificationTemplateService service) { this.service = service; }

    @PostMapping
    @PreAuthorize("hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public ResponseEntity<TemplateResponse> create(@Valid @RequestBody CreateTemplateRequest request) {
        TemplateResponse response = service.create(request);
        return ResponseEntity.created(URI.create("/api/notifications/v1/templates/" + response.id())).body(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public TemplateResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateTemplateRequest request) {
        return service.update(id, request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('notification.template.read') or hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public TemplateResponse get(@PathVariable UUID id) { return service.get(id); }

    @GetMapping
    @PreAuthorize("hasAuthority('notification.template.read') or hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public com.tattvamedha.moms.common.api.PageResponse<TemplateResponse> list(@RequestParam(required = false) String code,
                                       @RequestParam(required = false) NotificationType type,
                                       @RequestParam(required = false) NotificationChannel channel,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return service.list(code, type, channel, page, size);
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public TemplateResponse activate(@PathVariable UUID id) { return service.activate(id); }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public TemplateResponse deactivate(@PathVariable UUID id) { return service.deactivate(id); }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('notification.template.manage') or hasAuthority('platform.admin')")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}

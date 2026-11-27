package com.tattvamedha.moms.notification.controller;

import com.tattvamedha.moms.notification.dto.PreferenceRequest;
import com.tattvamedha.moms.notification.dto.PreferenceResponse;
import com.tattvamedha.moms.notification.service.NotificationPreferenceService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications/v1/preferences")
public class NotificationPreferenceController {
    private final NotificationPreferenceService service;

    public NotificationPreferenceController(NotificationPreferenceService service) { this.service = service; }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('notification.preference.read') or hasAuthority('platform.admin')")
    public List<PreferenceResponse> currentUserPreferences() { return service.currentUserPreferences(); }

    @PutMapping("/me")
    @PreAuthorize("hasAuthority('notification.preference.update') or hasAuthority('platform.admin')")
    public PreferenceResponse updateCurrentUser(@Valid @RequestBody PreferenceRequest request) {
        return service.upsertForCurrentUser(request);
    }

    @GetMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('notification.preference.manage') or hasAuthority('notification.delivery.manage') or hasAuthority('platform.admin')")
    public List<PreferenceResponse> userPreferences(@PathVariable UUID userId) {
        return service.preferencesForUser(userId);
    }

    @PutMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('notification.preference.manage') or hasAuthority('notification.delivery.manage') or hasAuthority('platform.admin')")
    public PreferenceResponse updateUser(@PathVariable UUID userId, @Valid @RequestBody PreferenceRequest request) {
        return service.upsertForUser(userId, request);
    }
}

package com.tattvamedha.moms.notification.reminder;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Appointment reminder timings of the signed-in hospital. */
@RestController
@RequestMapping("/api/notifications/v1/reminder-settings/appointment")
public class ReminderSettingsController {

    private final ReminderSettingsService settings;

    public ReminderSettingsController(ReminderSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('notification.settings.manage', 'notification.template.read', 'notification.template.manage', 'platform.admin')")
    public ReminderSettings get() {
        return settings.mine();
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('notification.settings.manage', 'notification.template.manage', 'platform.admin')")
    public ReminderSettings update(@Valid @RequestBody ReminderSettings request) {
        return settings.update(request);
    }
}

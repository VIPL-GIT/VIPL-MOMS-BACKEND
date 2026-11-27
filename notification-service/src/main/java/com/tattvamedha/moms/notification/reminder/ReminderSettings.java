package com.tattvamedha.moms.notification.reminder;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/**
 * Appointment reminder timings of one hospital. {@code offsetsMinutes}: minutes before the appointment (e.g. 1440 =
 * one day, 120 = two hours). {@code channels}: where reminders go (PUSH, IN_APP, SMS, EMAIL). Reminders that would fall
 * inside the quiet hours are moved to the end of the quiet window, never dropped.
 */
public record ReminderSettings(
        @NotNull(message = "Choose whether reminders are on or off") Boolean enabled,
        @NotNull @Size(min = 1, max = 4, message = "Choose between one and four reminder times") List<Integer> offsetsMinutes,
        @NotNull @Size(min = 1, max = 4) List<String> channels,
        LocalTime quietStart,
        LocalTime quietEnd,
        String updatedBy,
        Instant updatedAt,
        /** Read-only: true when the hospital has not saved its own settings yet. Ignored on update. */
        Boolean hospitalDefault) {

    /** Used when a hospital has not configured anything: one day and two hours before, push and in-app plus SMS. */
    public static ReminderSettings defaults() {
        return new ReminderSettings(true, List.of(1440, 120), List.of("PUSH", "IN_APP", "SMS"), LocalTime.of(21, 0),
                LocalTime.of(7, 0), null, null, true);
    }
}

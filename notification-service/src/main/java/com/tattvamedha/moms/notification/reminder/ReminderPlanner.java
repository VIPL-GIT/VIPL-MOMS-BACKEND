package com.tattvamedha.moms.notification.reminder;

import com.tattvamedha.moms.notification.dto.CreateNotificationRequest;
import com.tattvamedha.moms.notification.dto.RecipientRequest;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Turns a confirmed appointment into its reminders, using the hospital's settings (portal: Notifications → Reminders).
 * Each reminder is an ordinary notification scheduled in the database (durable across restarts), with the idempotency
 * key {@code reminder:<appointment>:<minutes>}, so a repeated confirmation never creates a second reminder.
 * A reminder that would land in the quiet hours moves to the end of the quiet window; one already in the past is skipped.
 */
@Component
public class ReminderPlanner {

    private static final Logger log = LoggerFactory.getLogger(ReminderPlanner.class);

    private final ReminderSettingsService settings;
    private final ZoneId zone;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ReminderPlanner(ReminderSettingsService settings, @Value("${moms.notification.timezone:Asia/Kolkata}") String zone) {
        this(settings, ZoneId.of(zone), Clock.systemUTC());
    }

    ReminderPlanner(ReminderSettingsService settings, ZoneId zone, Clock clock) {
        this.settings = settings;
        this.zone = zone;
        this.clock = clock;
    }

    /** The reminder requests for a confirmed appointment (possibly none). */
    public List<CreateNotificationRequest> remindersFor(CreateNotificationRequest confirmed) {
        if (confirmed.type() != NotificationType.APPOINTMENT_CONFIRMED || confirmed.metadata() == null
                || !(confirmed.metadata().get("appointmentAt") instanceof String at) || confirmed.externalReference() == null) {
            return List.of();
        }
        ReminderSettings s = settings.forHospital(confirmed.tenantId(), confirmed.hospitalId());
        if (!s.enabled()) {
            return List.of();
        }
        Instant appointmentAt = Instant.parse(at);
        Instant now = clock.instant();
        List<RecipientRequest> recipients = confirmed.recipients().stream()
                .filter(r -> s.channels().contains(r.channel().name())).toList();
        Map<String, Object> metadata = new LinkedHashMap<>(confirmed.metadata());
        metadata.put("reminderChannels", String.join(",", s.channels()));
        List<CreateNotificationRequest> out = new ArrayList<>();
        for (Integer minutes : s.offsetsMinutes()) {
            Instant sendAt = shiftOutOfQuietHours(appointmentAt.minusSeconds(minutes * 60L), s);
            if (!sendAt.isAfter(now.plusSeconds(60)) || !sendAt.isBefore(appointmentAt)) {
                continue; // too late for this reminder, or quiet hours pushed it past the appointment
            }
            out.add(new CreateNotificationRequest("reminder:" + confirmed.externalReference() + ":" + minutes,
                    confirmed.tenantId(), confirmed.hospitalId(), confirmed.externalReference(), NotificationType.APPOINTMENT_REMINDER,
                    confirmed.priority(), null, confirmed.locale(), sendAt, confirmed.commonVariables(), metadata, false,
                    recipients.isEmpty() ? placeholder() : recipients));
        }
        log.debug("Reminders planned externalReference={} count={}", confirmed.externalReference(), out.size());
        return out;
    }

    /** Channels the hospital wants for reminders (PUSH / IN_APP are added per linked patient account). */
    public List<NotificationChannel> appChannels(CreateNotificationRequest request) {
        List<NotificationChannel> channels = new ArrayList<>(List.of(NotificationChannel.PUSH, NotificationChannel.IN_APP));
        if (request.type() == NotificationType.APPOINTMENT_REMINDER && request.metadata() != null
                && request.metadata().get("reminderChannels") instanceof String allowed) {
            channels.removeIf(c -> !allowed.contains(c.name()));
        }
        return channels;
    }

    Instant shiftOutOfQuietHours(Instant at, ReminderSettings s) {
        if (s.quietStart() == null || s.quietEnd() == null) {
            return at;
        }
        ZonedDateTime local = at.atZone(zone);
        LocalTime t = local.toLocalTime();
        boolean overnight = s.quietStart().isAfter(s.quietEnd());
        boolean quiet = overnight ? (!t.isBefore(s.quietStart()) || t.isBefore(s.quietEnd()))
                : (!t.isBefore(s.quietStart()) && t.isBefore(s.quietEnd()));
        if (!quiet) {
            return at;
        }
        ZonedDateTime end = local.with(s.quietEnd());
        if (!end.isAfter(local)) {
            end = end.plusDays(1);
        }
        return end.toInstant();
    }

    /** A reminder with no direct (SMS/e-mail) recipient still needs one row; app recipients are added on creation. */
    private static List<RecipientRequest> placeholder() {
        return List.of();
    }
}

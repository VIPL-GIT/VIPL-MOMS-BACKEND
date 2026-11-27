package com.tattvamedha.moms.notification.reminder;

import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read and change a hospital's appointment-reminder schedule (web portal: Settings → Notifications). */
@Service
public class ReminderSettingsService {

    private static final Logger log = LoggerFactory.getLogger(ReminderSettingsService.class);
    private static final Set<String> CHANNELS = Set.of("PUSH", "IN_APP", "SMS", "EMAIL", "WHATSAPP");

    private final JdbcTemplate jdbc;
    private final CurrentActorService actors;

    public ReminderSettingsService(JdbcTemplate jdbc, CurrentActorService actors) {
        this.jdbc = jdbc;
        this.actors = actors;
    }

    /** For the caller's own hospital. */
    @Transactional(readOnly = true)
    public ReminderSettings mine() {
        return forHospital(requiredTenant(), requiredHospital());
    }

    @Transactional(readOnly = true)
    public ReminderSettings forHospital(UUID tenantId, UUID hospitalId) {
        if (tenantId == null || hospitalId == null) {
            return ReminderSettings.defaults();
        }
        List<ReminderSettings> rows = jdbc.query("""
                SELECT enabled, offsets_minutes, channels, quiet_start, quiet_end, updated_by, updated_at
                FROM notification_reminder_settings WHERE tenant_id = ? AND hospital_id = ? AND reminder_type = 'APPOINTMENT'""",
                (rs, i) -> new ReminderSettings(rs.getBoolean(1),
                        Arrays.stream(rs.getString(2).split(",")).map(String::trim).map(Integer::valueOf).toList(),
                        Arrays.stream(rs.getString(3).split(",")).map(String::trim).toList(),
                        rs.getObject(4, LocalTime.class), rs.getObject(5, LocalTime.class), rs.getString(6),
                        rs.getTimestamp(7).toInstant(), false),
                tenantId, hospitalId);
        return rows.isEmpty() ? ReminderSettings.defaults() : rows.get(0);
    }

    @Transactional
    public ReminderSettings update(ReminderSettings s) {
        UUID tenantId = requiredTenant();
        UUID hospitalId = requiredHospital();
        List<Integer> offsets = s.offsetsMinutes().stream().distinct().sorted((a, b) -> b - a).toList();
        for (Integer o : offsets) {
            if (o == null || o < 5 || o > 10080) {
                throw new NotificationValidationException("REMINDER_OFFSET_INVALID",
                        "Each reminder must be between 5 minutes and 7 days before the appointment.");
            }
        }
        for (String c : s.channels()) {
            if (!CHANNELS.contains(c)) {
                throw new NotificationValidationException("REMINDER_CHANNEL_INVALID", "Unknown channel: " + c);
            }
        }
        if ((s.quietStart() == null) != (s.quietEnd() == null)) {
            throw new NotificationValidationException("QUIET_HOURS_INCOMPLETE", "Set both the start and the end of the quiet hours, or neither.");
        }
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO notification_reminder_settings (id, tenant_id, hospital_id, reminder_type, enabled, offsets_minutes,
                    channels, quiet_start, quiet_end, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, 'APPOINTMENT', ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, hospital_id, reminder_type) DO UPDATE SET enabled = EXCLUDED.enabled,
                    offsets_minutes = EXCLUDED.offsets_minutes, channels = EXCLUDED.channels, quiet_start = EXCLUDED.quiet_start,
                    quiet_end = EXCLUDED.quiet_end, updated_by = EXCLUDED.updated_by, updated_at = EXCLUDED.updated_at,
                    version = notification_reminder_settings.version + 1""",
                UUID.randomUUID(), tenantId, hospitalId, s.enabled(), String.join(",", offsets.stream().map(String::valueOf).toList()),
                String.join(",", s.channels().stream().distinct().toList()), s.quietStart(), s.quietEnd(), actors.actor(),
                Timestamp.from(now), Timestamp.from(now));
        log.info("Reminder settings updated tenantId={} hospitalId={} enabled={} offsets={} channels={}",
                tenantId, hospitalId, s.enabled(), offsets, s.channels());
        return forHospital(tenantId, hospitalId);
    }

    private UUID requiredTenant() {
        return actors.tenantClaim().orElseThrow(() -> new NotificationValidationException("HOSPITAL_SCOPE_REQUIRED",
                "Reminder settings are managed by each hospital's own administrator. Sign in with a hospital account to view or change them."));
    }

    private UUID requiredHospital() {
        return actors.claimUuid("hospitalId").orElseThrow(() -> new NotificationValidationException("HOSPITAL_SCOPE_REQUIRED",
                "Reminder settings are managed by each hospital's own administrator. Sign in with a hospital account to view or change them."));
    }
}

package com.tattvamedha.moms.records.files;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Upload rules stored in PostgreSQL: platform → organisation → hospital, each level stricter than the one above.
 * Effective rules are cached briefly and the cache is cleared on every change made here (another instance of the
 * service picks a change up within {@link #CACHE_MILLIS}).
 */
@Service
public class FileSettingsService {

    private static final Logger log = LoggerFactory.getLogger(FileSettingsService.class);
    static final long CACHE_MILLIS = 30_000;

    public enum Level { PLATFORM, TENANT, HOSPITAL }

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final long ceilingBytes;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(FileSettings settings, long at) {
    }

    public FileSettingsService(JdbcTemplate jdbc, JsonMapper json,
                               @Value("${spring.servlet.multipart.max-file-size:25MB}") org.springframework.util.unit.DataSize ceiling) {
        this.jdbc = jdbc;
        this.json = json;
        this.ceilingBytes = ceiling.toBytes();
    }

    /** The server's fixed per-file request ceiling; no setting can go above it. */
    public long ceilingBytes() {
        return ceilingBytes;
    }

    /** The rules that apply in this organisation and hospital (either may be null). */
    public FileSettings effective(UUID tenantId, UUID hospitalId) {
        String key = tenantId + "|" + hospitalId;
        Cached c = cache.get(key);
        long now = System.currentTimeMillis();
        if (c != null && now - c.at() < CACHE_MILLIS) return c.settings();
        FileSettings platform = stored(Level.PLATFORM, null, null).orElse(FileSettings.empty()).over(FileSettings.defaults());
        FileSettings tenant = tenantId == null ? platform
                : stored(Level.TENANT, tenantId, null).orElse(FileSettings.empty()).over(platform);
        FileSettings hospital = hospitalId == null ? tenant
                : stored(Level.HOSPITAL, tenantId, hospitalId).orElse(FileSettings.empty()).over(tenant);
        cache.put(key, new Cached(hospital, now));
        return hospital;
    }

    /** What one level itself sets (empty values = inherited). */
    public FileSettings levelValues(Level level, UUID tenantId, UUID hospitalId) {
        return stored(level, tenantId, hospitalId).orElse(FileSettings.empty());
    }

    /** The effective rules of the level above (what this level inherits and must stay within). */
    public FileSettings parentOf(Level level, UUID tenantId) {
        return switch (level) {
            case PLATFORM -> null;
            case TENANT -> effective(null, null);
            case HOSPITAL -> effective(tenantId, null);
        };
    }

    @Transactional
    public FileSettings save(Level level, UUID tenantId, UUID hospitalId, FileSettings values, UUID actorId) {
        FileSettings parent = parentOf(level, tenantId);
        Map<String, String> problems = values.problems(parent, ceilingBytes);
        if (!problems.isEmpty()) {
            BusinessRuleException ex = new BusinessRuleException("FILE_SETTINGS_INVALID",
                    "Some upload rules are not allowed. Check the highlighted fields.");
            ex.withErrors(problems);
            throw ex;
        }
        Optional<FileSettings> old = stored(level, tenantId, hospitalId);
        String newJson = json.writeValueAsString(values);
        Timestamp now = Timestamp.from(Instant.now());
        int updated = jdbc.update("""
                UPDATE file_storage_settings SET settings = CAST(? AS jsonb), updated_by = ?, updated_at = ?, version = version + 1
                WHERE scope_type = ? AND tenant_id IS NOT DISTINCT FROM ? AND hospital_id IS NOT DISTINCT FROM ?""",
                newJson, actorId, now, level.name(), tenantId, hospitalId);
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO file_storage_settings (id, scope_type, tenant_id, hospital_id, settings, updated_by, created_at, updated_at)
                    VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?)""",
                    UUID.randomUUID(), level.name(), tenantId, hospitalId, newJson, actorId, now, now);
        }
        jdbc.update("""
                INSERT INTO file_storage_settings_history (id, scope_type, tenant_id, hospital_id, old_settings, new_settings, changed_by, changed_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, ?)""",
                UUID.randomUUID(), level.name(), tenantId, hospitalId,
                old.map(json::writeValueAsString).orElse(null), newJson, actorId, now);
        cache.clear();
        log.info("Upload rules changed level={} tenantId={} hospitalId={} by={}", level, tenantId, hospitalId, actorId);
        return values;
    }

    public record HistoryEntry(Instant changedAt, UUID changedBy, Map<String, Object> oldValues, Map<String, Object> newValues) {
    }

    @SuppressWarnings("unchecked")
    public List<HistoryEntry> history(Level level, UUID tenantId, UUID hospitalId, int limit) {
        return jdbc.query("""
                SELECT changed_at, changed_by, old_settings::text AS o, new_settings::text AS n FROM file_storage_settings_history
                WHERE scope_type = ? AND tenant_id IS NOT DISTINCT FROM ? AND hospital_id IS NOT DISTINCT FROM ?
                ORDER BY changed_at DESC LIMIT ?""",
                (rs, i) -> new HistoryEntry(rs.getTimestamp("changed_at").toInstant(), (UUID) rs.getObject("changed_by"),
                        rs.getString("o") == null ? null : json.readValue(rs.getString("o"), Map.class),
                        json.readValue(rs.getString("n"), Map.class)),
                level.name(), tenantId, hospitalId, Math.max(1, Math.min(limit, 100)));
    }

    private Optional<FileSettings> stored(Level level, UUID tenantId, UUID hospitalId) {
        List<String> rows = jdbc.queryForList("""
                SELECT settings::text FROM file_storage_settings
                WHERE scope_type = ? AND tenant_id IS NOT DISTINCT FROM ? AND hospital_id IS NOT DISTINCT FROM ?""",
                String.class, level.name(), tenantId, hospitalId);
        if (rows.isEmpty()) return Optional.empty();
        try {
            return Optional.of(json.readValue(rows.get(0), FileSettings.class));
        } catch (RuntimeException ex) {
            log.error("Stored upload rules could not be read level={} tenantId={} hospitalId={}", level, tenantId, hospitalId);
            return Optional.empty();
        }
    }
}

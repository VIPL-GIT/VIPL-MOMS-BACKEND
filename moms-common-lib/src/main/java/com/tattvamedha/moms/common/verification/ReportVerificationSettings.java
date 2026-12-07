package com.tattvamedha.moms.common.verification;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-hospital choice of how reports are verified: by a second person (four-eyes, the default) or by the same person
 * who entered them (small laboratories, single-radiologist centres, night duty).
 *
 * <p>Each service that verifies reports (laboratory, radiology, treatment for procedures/ECG) keeps its own row in
 * its own {@code report_verification_settings} table, so a verify call never depends on another service. A hospital
 * without a row requires a second person. Every change is audited with the reason; the row keeps who changed it last.
 */
public class ReportVerificationSettings {

    private static final Logger log = LoggerFactory.getLogger(ReportVerificationSettings.class);

    /** What the hospital chose for this kind of report. {@code configured=false} means the default is in force. */
    public record Setting(String area, boolean secondPersonRequired, boolean configured, Instant updatedAt,
                          String updatedByName, String reason) {
    }

    private final JdbcTemplate jdbc;
    private final AuditPublisher audit;
    private final String area;

    /** @param area LABORATORY, IMAGING or PROCEDURE: the reports this service verifies. */
    public ReportVerificationSettings(JdbcTemplate jdbc, AuditPublisher audit, String area) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.area = area;
    }

    public String area() {
        return area;
    }

    /** {@code true} unless the hospital chose single-person verification. */
    public boolean secondPersonRequired(UUID tenantId, UUID hospitalId) {
        return get(tenantId, hospitalId).secondPersonRequired();
    }

    public Setting get(UUID tenantId, UUID hospitalId) {
        List<Setting> rows = jdbc.query("""
                SELECT second_person_required, updated_at, updated_by_name, reason
                FROM report_verification_settings WHERE tenant_id = ? AND hospital_id = ? AND area = ?
                """, (rs, i) -> new Setting(area, rs.getBoolean(1), true, rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4)),
                tenantId, hospitalId, area);
        return rows.isEmpty() ? new Setting(area, true, false, null, null, null) : rows.get(0);
    }

    /**
     * Changes the hospital's choice. A reason is required because this changes a patient-safety control.
     * Saving the same choice again only refreshes who confirmed it.
     */
    @Transactional
    public Setting update(UUID tenantId, UUID hospitalId, boolean secondPersonRequired, String reason,
                          UUID actorId, String actorName) {
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 500) {
            throw new BusinessRuleException("REASON_REQUIRED", "Give a reason of 3 to 500 characters for changing report verification.");
        }
        Setting before = get(tenantId, hospitalId);
        Instant now = Instant.now();
        String name = actorName == null || actorName.isBlank() ? "Unknown user" : actorName.trim();
        jdbc.update("""
                INSERT INTO report_verification_settings
                  (id, tenant_id, hospital_id, area, second_person_required, reason, updated_by, updated_by_name, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                ON CONFLICT (tenant_id, hospital_id, area) DO UPDATE SET
                  second_person_required = EXCLUDED.second_person_required, reason = EXCLUDED.reason,
                  updated_by = EXCLUDED.updated_by, updated_by_name = EXCLUDED.updated_by_name,
                  updated_at = EXCLUDED.updated_at, version = report_verification_settings.version + 1
                """, UUID.randomUUID(), tenantId, hospitalId, area, secondPersonRequired, why, actorId, name,
                Timestamp.from(now), Timestamp.from(now));
        String from = before.secondPersonRequired() ? "two people" : "one person";
        String to = secondPersonRequired ? "two people" : "one person";
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "REPORT_VERIFICATION_SETTING_CHANGED",
                "ReportVerificationSetting", hospitalId, null, area + ": " + from + " -> " + to + ". Reason: " + why);
        log.info("Report verification setting changed area={} hospitalId={} secondPersonRequired={}", area, hospitalId, secondPersonRequired);
        return get(tenantId, hospitalId);
    }
}

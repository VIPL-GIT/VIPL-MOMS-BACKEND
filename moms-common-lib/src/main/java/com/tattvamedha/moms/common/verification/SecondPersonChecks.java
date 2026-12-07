package com.tattvamedha.moms.common.verification;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Several second-person checks kept by one service (billing: discounts and refunds; stores: requisitions and purchase
 * orders). Each kind is switched on or off per hospital with {@link ReportVerificationSettings}, in this service's own
 * {@code report_verification_settings} table. No row means a second person is required.
 */
public class SecondPersonChecks {

    private final Map<String, ReportVerificationSettings> byArea = new LinkedHashMap<>();

    public SecondPersonChecks(JdbcTemplate jdbc, AuditPublisher audit, String... areas) {
        for (String area : areas) {
            byArea.put(area, new ReportVerificationSettings(jdbc, audit, area));
        }
    }

    public Set<String> areas() {
        return byArea.keySet();
    }

    /** The setting for one kind; accepts "purchase-order" as well as "PURCHASE_ORDER". */
    public ReportVerificationSettings area(String area) {
        String key = area == null ? "" : area.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        ReportVerificationSettings s = byArea.get(key);
        if (s == null) {
            throw new ResourceNotFoundException("SECOND_PERSON_CHECK_NOT_FOUND", "There is no second-person check called " + area + ".");
        }
        return s;
    }

    public boolean secondPersonRequired(String area, UUID tenantId, UUID hospitalId) {
        return area(area).secondPersonRequired(tenantId, hospitalId);
    }

    public ReportVerificationSettings.Setting get(String area, UUID tenantId, UUID hospitalId) {
        return area(area).get(tenantId, hospitalId);
    }

    /**
     * Changes one kind, with its audit record, in one transaction. Subclasses are Spring beans, so this method runs
     * through the transaction proxy (the per-area objects are plain objects and have none of their own).
     */
    @Transactional
    public ReportVerificationSettings.Setting update(String area, UUID tenantId, UUID hospitalId, boolean secondPersonRequired,
                                                     String reason, UUID actorId, String actorName) {
        return area(area).update(tenantId, hospitalId, secondPersonRequired, reason, actorId, actorName);
    }
}

package com.tattvamedha.moms.pharmacy.service;

import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.pharmacy.repository.MedicineBatchRepository;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pharmacy stock alerts: medicines at or below their reorder level and batches expiring soon. Runs after every
 * dispensing (only for the hospital concerned, deduplicated per day) and as a daily sweep over all hospitals.
 * Uses the same aggregate queries as the pharmacy dashboard; one summary per hospital and day goes to accounts
 * holding {@code audience-permission} there.
 */
@Service
public class PharmacyAlertService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(PharmacyAlertService.class);

    private final MedicineBatchRepository batches;
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String audience;
    private final int expiryDays;

    @Autowired(required = false)
    private NotificationPublisher publisher;

    public PharmacyAlertService(MedicineBatchRepository batches, JdbcTemplate jdbc,
                                @Value("${moms.pharmacy.alerts.enabled:true}") boolean enabled,
                                @Value("${moms.pharmacy.alerts.audience-permission:pharmacy.stock.manage}") String audience,
                                @Value("${moms.pharmacy.alerts.expiry-days:60}") int expiryDays) {
        this.batches = batches;
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.audience = audience;
        this.expiryDays = expiryDays;
    }

    /** Re-evaluates one hospital; returns true when an alert was queued. Call inside a transaction. */
    public boolean evaluate(UUID tenantId, UUID hospitalId) {
        if (!enabled || publisher == null || hospitalId == null) {
            return false;
        }
        LocalDate today = LocalDate.now();
        long low = batches.lowStock(tenantId, hospitalId, null, today, PageRequest.of(0, 1)).getTotalElements();
        long expiring = batches.expiring(tenantId, hospitalId, null, today.plusDays(expiryDays), PageRequest.of(0, 1))
                .getTotalElements();
        if (low == 0 && expiring == 0) {
            return false;
        }
        String message = ((low > 0 ? low + " medicine(s) at or below reorder level. " : "")
                + (expiring > 0 ? expiring + " batch(es) expire within " + expiryDays + " days." : "")).trim();
        // Low-stock counts can grow during the day: the key includes the count, so a worse situation alerts again.
        String key = "pharmacy-alert:" + hospitalId + ":" + today + ":" + low + ":" + expiring;
        publisher.toStaff(tenantId, hospitalId, "INVENTORY_ALERT", key, null, audience, "momsstaff://pharmacy",
                Map.of("message", message, "kind", "PHARMACY_STOCK", "lowStock", low, "expiring", expiring),
                "Hospital", hospitalId);
        log.info("Pharmacy stock alert queued hospitalId={} lowStock={} expiring={}", hospitalId, low, expiring);
        return true;
    }


    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.pharmacy.alerts.cron:0 20 7 * * *}")
    public void sweepOnSchedule() {
        if (jobLock == null) {
            sweep();
            return;
        }
        jobLock.runExclusiveInTransaction("pharmacy.stock-alerts", java.time.Duration.ofHours(1), java.time.Duration.ofMinutes(10), () -> sweep());
    }

    @Transactional
    public int sweep() {
        int[] n = {0};
        jdbc.query("SELECT DISTINCT tenant_id, hospital_id FROM pharmacy_stores WHERE status = 'ACTIVE'", rs -> {
            if (evaluate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class))) {
                n[0]++;
            }
        });
        return n[0];
    }
}

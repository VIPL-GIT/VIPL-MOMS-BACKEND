package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.repository.StockBalanceRepository;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inventory alerts for the hospital's purchasing staff (MOMS Staff push + in-app, through notification-service).
 *
 * <ul>
 *   <li>Out of stock / at or below reorder level: checked right after every stock decrease (issue, negative
 *       adjustment), in the same transaction, through the outbox - so an alert is never lost and never sent for a
 *       change that rolled back.</li>
 *   <li>Expiry: one daily summary per hospital of batches that expired or expire within {@code expiry-days}.</li>
 * </ul>
 * Alerts are hospital-scoped, go only to accounts holding {@code audience-permission} at that hospital (resolved
 * by notification-service through auth-service), and are deduplicated per store, item, kind and day.
 */
@Service
public class InventoryAlertService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private static final Logger log = LoggerFactory.getLogger(InventoryAlertService.class);

    private final StockBalanceRepository balances;
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String audience;
    private final int expiryDays;

    @Autowired(required = false)
    private NotificationPublisher publisher;

    public InventoryAlertService(StockBalanceRepository balances, JdbcTemplate jdbc,
                                 @Value("${moms.inventory.alerts.enabled:true}") boolean enabled,
                                 @Value("${moms.inventory.alerts.audience-permission:inventory.procurement.manage}") String audience,
                                 @Value("${moms.inventory.alerts.expiry-days:30}") int expiryDays) {
        this.balances = balances;
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.audience = audience;
        this.expiryDays = expiryDays;
    }

    /** Call inside the transaction that decreased stock of {@code item} in {@code store}. */
    public void afterStockDecrease(Scope scope, InventoryStore store, InventoryItem item) {
        if (!enabled || publisher == null) {
            return;
        }
        long onHand = balances.onHand(store.getId(), item.getId());
        int reorderLevel = item.getReorderLevel() == null ? 0 : item.getReorderLevel();
        String kind;
        String message;
        if (onHand <= 0) {
            kind = "OUT_OF_STOCK";
            message = item.getName() + " is out of stock in " + store.getName() + ".";
        } else if (onHand <= reorderLevel) {
            kind = "LOW_STOCK";
            message = item.getName() + " is at or below its reorder level in " + store.getName() + " (" + onHand + " left).";
        } else {
            return;
        }
        String key = "inventory-alert:" + kind + ":" + store.getId() + ":" + item.getId() + ":" + LocalDate.now();
        publisher.toStaff(scope.tenantId(), scope.hospitalId(), "INVENTORY_ALERT", key, null, audience,
                "momsstaff://inventory", Map.of("message", message, "kind", kind, "onHand", onHand), "InventoryItem", item.getId());
        log.info("Inventory alert queued kind={} storeId={} itemId={} onHand={}", kind, store.getId(), item.getId(), onHand);
    }

    /** Daily summary of expired and soon-expiring stock, one per hospital. */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.inventory.alerts.expiry-cron:0 15 7 * * *}")
    public void expirySweepOnSchedule() {
        if (jobLock == null) {
            expirySweep();
            return;
        }
        jobLock.runExclusiveInTransaction("inventory.expiry-alerts", java.time.Duration.ofHours(1), java.time.Duration.ofMinutes(10), () -> expirySweep());
    }

    @Transactional
    public int expirySweep() {
        if (!enabled || publisher == null) {
            return 0;
        }
        LocalDate today = LocalDate.now();
        int[] queued = {0};
        jdbc.query("""
                SELECT tenant_id, hospital_id,
                       COUNT(*) FILTER (WHERE expiry_date < CURRENT_DATE) AS expired,
                       COUNT(*) FILTER (WHERE expiry_date >= CURRENT_DATE) AS expiring
                FROM stock_balances
                WHERE quantity > 0 AND expiry_date IS NOT NULL AND expiry_date <= CURRENT_DATE + ?
                GROUP BY tenant_id, hospital_id""", rs -> {
            UUID tenant = rs.getObject(1, UUID.class);
            UUID hospital = rs.getObject(2, UUID.class);
            long expired = rs.getLong(3);
            long expiring = rs.getLong(4);
            String message = (expired > 0 ? expired + " stock batch(es) have expired and should be removed from use. " : "")
                    + (expiring > 0 ? expiring + " batch(es) expire within " + expiryDays + " days." : "");
            publisher.toStaff(tenant, hospital, "INVENTORY_ALERT", "inventory-expiry:" + hospital + ":" + today, null,
                    audience, "momsstaff://inventory", Map.of("message", message.trim(), "kind", "EXPIRY"),
                    "Hospital", hospital);
            queued[0]++;
        }, expiryDays);
        if (queued[0] > 0) {
            log.info("Inventory expiry alerts queued for {} hospital(s)", queued[0]);
        }
        return queued[0];
    }
}

package com.tattvamedha.moms.pharmacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.pharmacy.service.PharmacyAlertService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/** Pharmacy stock alerts: one hospital-scoped summary, recipients by permission, deduplicated, re-sent when worse. */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PharmacyAlertIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired PharmacyAlertService alerts;
    @Autowired TransactionTemplate tx;

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();

    private UUID store() {
        UUID s = UUID.randomUUID();
        jdbc.update("INSERT INTO pharmacy_stores (id, tenant_id, hospital_id, code, name, store_type, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'OPD pharmacy', 'OPD', now(), now())", s, tenant, hospital, "P" + s.toString().substring(0, 6));
        return s;
    }

    private void medicine(UUID store, String name, int reorderLevel, int onHand, int expiresInDays) {
        UUID med = UUID.randomUUID();
        jdbc.update("INSERT INTO stock_policies (id, tenant_id, hospital_id, store_id, medicine_id, medicine_name, reorder_level, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, now(), now())", UUID.randomUUID(), tenant, hospital, store, med, name, reorderLevel);
        jdbc.update("INSERT INTO medicine_batches (id, tenant_id, hospital_id, store_id, medicine_id, medicine_name, batch_number, expiry_date, "
                + "quantity_on_hand, unit_cost, mrp, selling_price, gst_percent, received_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'B1', current_date + ?, ?, 1, 2, 2, 12, now(), now(), now())",
                UUID.randomUUID(), tenant, hospital, store, med, name, expiresInDays, onHand);
    }

    private int alertCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE event_type = 'NOTIFICATION_INVENTORY_ALERT' AND hospital_id = ?",
                Integer.class, hospital);
    }

    @Test
    void lowStockAndExpiryProduceOneDeduplicatedSummaryForThePharmacyPermission() {
        UUID s = store();
        medicine(s, "Paracetamol 500 mg", 100, 40, 400);     // low stock
        medicine(s, "Amoxicillin 250 mg", 10, 50, 20);       // expiring
        medicine(s, "Cetirizine 10 mg", 10, 50, 400);        // fine
        Boolean queued = tx.execute(st -> alerts.evaluate(tenant, hospital));
        assertThat(queued).isTrue();
        String payload = jdbc.queryForObject("SELECT payload::text FROM outbox_events WHERE event_type = 'NOTIFICATION_INVENTORY_ALERT' AND hospital_id = ?",
                String.class, hospital);
        assertThat(payload).contains("1 medicine(s) at or below reorder level").contains("1 batch(es) expire within 60 days")
                .contains("\"audienceAuthority\": \"pharmacy.stock.manage\"").doesNotContain("Paracetamol");
        tx.execute(st -> alerts.evaluate(tenant, hospital));
        assertThat(alertCount()).isEqualTo(1);               // same situation, same day: no duplicate
        medicine(s, "Ibuprofen 400 mg", 100, 1, 400);        // worse: alerts again
        tx.execute(st -> alerts.evaluate(tenant, hospital));
        assertThat(alertCount()).isEqualTo(2);
        Integer swept = tx.execute(st -> alerts.sweep());
        assertThat(swept).isGreaterThanOrEqualTo(1);
        assertThat(alertCount()).isEqualTo(2);
    }

    @Test
    void healthyStockQueuesNothing() {
        UUID s = store();
        medicine(s, "ORS sachet", 10, 100, 500);
        Boolean none = tx.execute(st -> alerts.evaluate(tenant, hospital));
        assertThat(none).isFalse();
        assertThat(alertCount()).isZero();
    }
}

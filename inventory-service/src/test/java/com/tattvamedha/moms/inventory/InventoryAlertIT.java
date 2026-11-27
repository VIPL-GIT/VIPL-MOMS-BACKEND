package com.tattvamedha.moms.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tattvamedha.moms.inventory.service.InventoryAlertService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Inventory alerts: low-stock and out-of-stock alerts are queued (outbox) in the stock transaction, hospital-scoped,
 * addressed to the purchasing permission, deduplicated per day; failed adjustments queue nothing; the daily expiry
 * sweep queues one summary per hospital.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class InventoryAlertIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryAlertService alerts;

    JwtRequestPostProcessor storekeeper() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "store").claim("roles", List.of("STAFF")))
                .authorities(List.<GrantedAuthority>of(new SimpleGrantedAuthority("inventory.stock.adjust")));
    }

    private UUID balance(String itemName, int reorderLevel, int quantity, String expiry) {
        UUID store = UUID.randomUUID();
        UUID item = UUID.randomUUID();
        UUID balance = UUID.randomUUID();
        jdbc.update("INSERT INTO inventory_stores (id, tenant_id, hospital_id, code, name, created_at, updated_at) VALUES (?, ?, ?, ?, 'Main store', now(), now())",
                store, tenant, hospital, "S" + store.toString().substring(0, 6));
        jdbc.update("INSERT INTO inventory_items (id, tenant_id, hospital_id, code, name, category, unit_of_measure, reorder_level, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, 'CONSUMABLE', 'BOX', ?, now(), now())", item, tenant, hospital, "I" + item.toString().substring(0, 6), itemName, reorderLevel);
        jdbc.update("INSERT INTO stock_balances (id, tenant_id, hospital_id, store_id, item_id, batch_number, expiry_date, quantity, unit_cost, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, 'B1', ?::date, ?, 10, now(), now())", balance, tenant, hospital, store, item, expiry, quantity);
        return balance;
    }

    private void adjust(UUID balance, int delta, int expectedStatus) throws Exception {
        mvc.perform(post("/api/v1/inventory/stock/" + balance + "/adjustments").with(storekeeper())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantityDelta\":" + delta + ",\"reason\":\"Count correction\"}"))
                .andExpect(status().is(expectedStatus));
    }

    private List<Map<String, Object>> alertsFor(String like) {
        return jdbc.queryForList("SELECT payload::text AS payload FROM outbox_events WHERE event_type = 'NOTIFICATION_INVENTORY_ALERT' "
                + "AND hospital_id = ? AND payload::text LIKE ?", hospital, "%" + like + "%");
    }

    @Test
    void lowAndOutOfStockAlertsAreQueuedOncePerDayForThePurchasingPermission() throws Exception {
        UUID gloves = balance("Surgical gloves", 20, 30, null);
        adjust(gloves, -5, 200);                       // 25 left: above reorder level, no alert
        assertThat(alertsFor("Surgical gloves")).isEmpty();
        adjust(gloves, -10, 200);                      // 15 left: low stock
        adjust(gloves, -1, 200);                       // still low: same day, no duplicate
        List<Map<String, Object>> low = alertsFor("LOW_STOCK");
        assertThat(low).hasSize(1);
        String payload = (String) low.get(0).get("payload");
        assertThat(payload).contains("\"audienceAuthority\": \"inventory.procurement.manage\"")
                .contains("Surgical gloves").contains(hospital.toString());
        adjust(gloves, -20, 422);                      // cannot go negative: refused, nothing queued
        adjust(gloves, -14, 200);                      // 0 left
        assertThat(alertsFor("OUT_OF_STOCK")).hasSize(1);
    }

    @Test
    void expirySweepQueuesOneSummaryPerHospital() {
        balance("Saline 500 ml", 0, 10, java.time.LocalDate.now().minusDays(2).toString());
        balance("Dextrose 5%", 0, 10, java.time.LocalDate.now().plusDays(10).toString());
        balance("Cotton roll", 0, 10, java.time.LocalDate.now().plusDays(200).toString());
        assertThat(alerts.expirySweep()).isGreaterThanOrEqualTo(1);
        List<Map<String, Object>> expiry = alertsFor("EXPIRY");
        assertThat(expiry).hasSize(1);
        assertThat((String) expiry.get(0).get("payload")).contains("1 stock batch(es) have expired").contains("1 batch(es) expire within 30 days");
        alerts.expirySweep();                          // same day again: deduplicated by key
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE event_type = 'NOTIFICATION_INVENTORY_ALERT' "
                + "AND hospital_id = ? AND payload::text LIKE '%EXPIRY%'", Integer.class, hospital)).isEqualTo(1);
    }
}

package com.tattvamedha.moms.pharmacy;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Real PostgreSQL: the shared /internal/references endpoint (used before another service deletes a medicine) and
 * the low-stock / expiring alerts, which are now computed and paged in one query each.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ReferencesAndAlertsIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID tenant;
    UUID hospital;
    UUID store;
    final UUID out = UUID.randomUUID();
    final UUID low = UUID.randomUUID();
    final UUID fine = UUID.randomUUID();

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
        store = UUID.randomUUID();
        jdbc.update("insert into pharmacy_stores(id,tenant_id,hospital_id,code,name,store_type,status,created_at,updated_at) values (?,?,?,?,?, 'OPD','ACTIVE',now(),now())",
                store, tenant, hospital, "S" + System.nanoTime() % 100000, "OPD pharmacy");
        for (Object[] p : new Object[][] {{out, "Amoxicillin"}, {low, "Cetirizine"}, {fine, "Paracetamol"}}) {
            jdbc.update("insert into stock_policies(id,tenant_id,hospital_id,store_id,medicine_id,medicine_name,reorder_level,created_at,updated_at) values (?,?,?,?,?,?,10,now(),now())",
                    UUID.randomUUID(), tenant, hospital, store, p[0], p[1]);
        }
        batch(low, "Cetirizine", "C1", LocalDate.now().plusDays(20), 5);           // low and expiring soon
        batch(fine, "Paracetamol", "P1", LocalDate.now().plusYears(1), 50);        // healthy
        batch(fine, "Paracetamol", "P0", LocalDate.now().minusDays(1), 900);      // expired: must not count as usable
    }

    private void batch(UUID medicine, String name, String number, LocalDate expiry, int qty) {
        jdbc.update("""
                insert into medicine_batches(id,tenant_id,hospital_id,store_id,medicine_id,medicine_name,batch_number,expiry_date,quantity_on_hand,
                    unit_cost,mrp,selling_price,gst_percent,received_at,status,created_at,updated_at)
                values (?,?,?,?,?,?,?,?,?,1,2,2,12,now(),'ACTIVE',now(),now())""",
                UUID.randomUUID(), tenant, hospital, store, medicine, name, number, expiry, qty);
    }

    JwtRequestPostProcessor staff() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "pharmacist").claim("roles", List.of("STAFF")))
                .authorities(new SimpleGrantedAuthority("pharmacy.read"));
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("username", "svc-medicine-service"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
    }

    @Test
    void referenceEndpointCountsEveryTableAndIsServiceOnly() throws Exception {
        // 'fine' has one policy and two batches.
        mvc.perform(get("/internal/references/medicine/" + fine).with(service()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(3));
        mvc.perform(get("/internal/references/medicine/" + UUID.randomUUID()).with(service()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(0));
        mvc.perform(get("/internal/references/no-such-type/" + fine).with(service())).andExpect(status().isNotFound());
        mvc.perform(get("/internal/references/medicine/" + fine).with(staff())).andExpect(status().isForbidden());
    }

    @Test
    void aPendingOutboxEventMentioningTheRecordCountsAsAReference() throws Exception {
        UUID medicine = UUID.randomUUID();
        String key = "it-pending-" + medicine;
        jdbc.update("""
                INSERT INTO outbox_events (id, event_type, aggregate_type, aggregate_id, destination_service, destination_path,
                    idempotency_key, payload, status, next_attempt_at, created_at)
                VALUES (?, 'STOCK_EVENT', 'Stock', null, 'reporting-service', '/x', ?, ?::jsonb, 'PENDING', now(), now())""",
                UUID.randomUUID(), key, "{\"medicineId\":\"" + medicine + "\"}");
        // No stock rows yet, but a queued event will carry the medicine to another service: still in use.
        mvc.perform(get("/internal/references/medicine/" + medicine).with(service()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(1));
        jdbc.update("UPDATE outbox_events SET status = 'PUBLISHED' WHERE idempotency_key = ?", key);
        mvc.perform(get("/internal/references/medicine/" + medicine).with(service()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(0));
    }

    @Test
    void lowStockAndExpiringAlertsArePagedFromTheDatabase() throws Exception {
        mvc.perform(get("/api/v1/pharmacy/alerts/low-stock").with(staff()).header("X-Hospital-Id", hospital.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].medicineName").value("Amoxicillin"))
                .andExpect(jsonPath("$.data.content[0].alertType").value("OUT_OF_STOCK"))
                .andExpect(jsonPath("$.data.content[1].usableQuantity").value(5))
                .andExpect(jsonPath("$.data.content[1].alertType").value("BELOW_REORDER_LEVEL"));
        mvc.perform(get("/api/v1/pharmacy/alerts/low-stock?size=1&page=1").with(staff()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].medicineName").value("Cetirizine"))
                .andExpect(jsonPath("$.data.last").value(true));
        mvc.perform(get("/api/v1/pharmacy/alerts/expiring?days=30").with(staff()))
                .andExpect(status().isOk())
                // Soonest first; a batch already past expiry but not yet marked EXPIRED by the nightly job is listed too.
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].batchNumber").value("P0"))
                .andExpect(jsonPath("$.data.content[1].batchNumber").value("C1"));
    }
}

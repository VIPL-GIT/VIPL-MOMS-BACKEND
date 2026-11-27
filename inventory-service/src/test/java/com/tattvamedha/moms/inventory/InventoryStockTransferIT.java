package com.tattvamedha.moms.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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

/** Phase 9: stock transfers between inventory stores against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class InventoryStockTransferIT {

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

    JwtRequestPostProcessor user(UUID hosp, String authority) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hosp.toString()).claim("username", "store").claim("roles", List.of("STAFF")))
                .authorities(List.<GrantedAuthority>of(new SimpleGrantedAuthority(authority)));
    }

    UUID store(UUID hosp) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inventory_stores (id, tenant_id, hospital_id, code, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?, now(), now())",
                id, tenant, hosp, "S" + id.toString().substring(0, 6), "Store " + id.toString().substring(0, 4));
        return id;
    }

    UUID item() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inventory_items (id, tenant_id, hospital_id, code, name, category, unit_of_measure, reorder_level, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'Surgical gloves', 'CONSUMABLE', 'BOX', 0, now(), now())", id, tenant, hospital, "I" + id.toString().substring(0, 6));
        return id;
    }

    void balance(UUID store, UUID item, String batch, String expiry, int qty) {
        jdbc.update("INSERT INTO stock_balances (id, tenant_id, hospital_id, store_id, item_id, batch_number, expiry_date, quantity, unit_cost, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?::date, ?, 10, now(), now())", UUID.randomUUID(), tenant, hospital, store, item, batch, expiry, qty);
    }

    org.springframework.test.web.servlet.ResultActions transfer(UUID from, UUID to, UUID item, int qty, String key, String authority) throws Exception {
        var req = post("/api/v1/inventory/stock/transfers").with(user(hospital, authority)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceStoreId\":\"" + from + "\",\"targetStoreId\":\"" + to + "\",\"itemId\":\"" + item
                        + "\",\"quantity\":" + qty + ",\"reason\":\"OT top-up\"}");
        if (key != null) {
            req = req.header("Idempotency-Key", key);
        }
        return mvc.perform(req);
    }

    int qty(UUID store, UUID item, String batch) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(quantity), 0) FROM stock_balances WHERE store_id = ? AND item_id = ? AND batch_number = ?",
                Integer.class, store, item, batch);
    }

    @Test
    void transferMovesEarliestExpiryFirstOnceAndSkipsExpiredStock() throws Exception {
        UUID main = store(hospital);
        UUID ot = store(hospital);
        UUID gloves = item();
        java.time.LocalDate today = java.time.LocalDate.now();
        balance(main, gloves, "OLD", today.minusDays(1).toString(), 50);   // expired: never moved
        balance(main, gloves, "B1", today.plusDays(30).toString(), 5);
        balance(main, gloves, "B2", today.plusDays(300).toString(), 10);

        transfer(main, ot, gloves, 3, null, "inventory.read").andExpect(status().isForbidden());
        transfer(main, main, gloves, 3, null, "inventory.stock.issue").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SAME_STORE_TRANSFER"));
        transfer(main, store(UUID.randomUUID()), gloves, 3, null, "inventory.stock.issue").andExpect(status().isNotFound());
        transfer(main, ot, gloves, 16, null, "inventory.stock.issue").andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(qty(main, gloves, "B1")).isEqualTo(5);                   // refused transfer rolled back

        String key = "t-" + UUID.randomUUID();
        String json = transfer(main, ot, gloves, 8, key, "inventory.stock.issue").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.destination.length()").value(2)).andReturn().getResponse().getContentAsString();
        String transferId = com.jayway.jsonpath.JsonPath.read(json, "$.data.transferId");
        transfer(main, ot, gloves, 8, key, "inventory.stock.issue").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transferId").value(transferId));
        assertThat(qty(main, gloves, "B1")).isZero();
        assertThat(qty(main, gloves, "B2")).isEqualTo(7);
        assertThat(qty(ot, gloves, "B1")).isEqualTo(5);
        assertThat(qty(ot, gloves, "B2")).isEqualTo(3);
        assertThat(qty(main, gloves, "OLD")).isEqualTo(50);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements WHERE reference_type = 'TRANSFER' AND reference_id = ?::uuid",
                Integer.class, transferId)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT SUM(quantity) FROM stock_movements WHERE reference_type = 'TRANSFER' AND reference_id = ?::uuid",
                Integer.class, transferId)).isZero();
    }
}

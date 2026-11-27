package com.tattvamedha.moms.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Permanent deletion of supplier, item and store masters, and reorder alerts, against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class MasterDeletionIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.platform.deletion.quiet-period-seconds", () -> "0");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "store-keeper").claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities)
                        .map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static final JwtRequestPostProcessor MANAGER = user(HOSPITAL, "inventory.master.manage", "inventory.read", "inventory.procurement.manage");

    private String create(String path, String body) throws Exception {
        String json = mvc.perform(post(path).with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    private void deactivate(String path, String id) throws Exception {
        mvc.perform(patch(path + "/" + id + "/status").with(MANAGER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Created by mistake\"}")).andExpect(status().isOk());
    }

    private long rows(String table, String id) {
        return jdbc.queryForObject("select count(*) from " + table + " where id = ?::uuid", Long.class, id);
    }

    private static String code(String prefix) {
        return prefix + System.nanoTime() % 1_000_000;
    }

    @Test
    void mastersWithPurchaseHistoryAreProtectedAndUnusedOnesAreRemoved() throws Exception {
        String supplier = create("/api/v1/inventory/suppliers", "{\"code\":\"%s\",\"name\":\"Medline\"}".formatted(code("SUP")));
        String store = create("/api/v1/inventory/stores", "{\"code\":\"%s\",\"name\":\"Main store\"}".formatted(code("ST")));
        String item = create("/api/v1/inventory/items", """
                {"code":"%s","name":"Gauze roll","category":"CONSUMABLE","unitOfMeasure":"ROLL","reorderLevel":10,"gstPercent":12}""".formatted(code("IT")));
        mvc.perform(post("/api/v1/inventory/purchase-orders").with(MANAGER).contentType(MediaType.APPLICATION_JSON).content("""
                {"supplierId":"%s","storeId":"%s","lines":[{"itemId":"%s","quantity":5,"unitPrice":20}]}""".formatted(supplier, store, item)))
                .andExpect(status().isCreated());

        // Reorder alert: item has no stock in the store, so it is listed (one aggregate query, paged).
        mvc.perform(get("/api/v1/inventory/stock/reorder-alerts?storeId=" + store).with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].itemName").value("Gauze roll"))
                .andExpect(jsonPath("$.data.content[0].onHand").value(0));

        deactivate("/api/v1/inventory/suppliers", supplier);
        mvc.perform(delete("/api/v1/inventory/suppliers/" + supplier).with(MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLIER_HAS_PURCHASE_HISTORY"))
                .andExpect(jsonPath("$.message").value("This supplier cannot be deleted because it has purchase history."));
        deactivate("/api/v1/inventory/items", item);
        mvc.perform(delete("/api/v1/inventory/items/" + item).with(MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVENTORY_ITEM_HAS_PURCHASE_HISTORY"));
        deactivate("/api/v1/inventory/stores", store);
        mvc.perform(delete("/api/v1/inventory/stores/" + store).with(MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STORE_HAS_PURCHASE_HISTORY"));
        assertThat(rows("suppliers", supplier) + rows("inventory_items", item) + rows("inventory_stores", store)).isEqualTo(3);

        // A supplier created by mistake and never used.
        String unused = create("/api/v1/inventory/suppliers", "{\"code\":\"%s\",\"name\":\"Typo Supplies\"}".formatted(code("SUP")));
        mvc.perform(delete("/api/v1/inventory/suppliers/" + unused).with(MANAGER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DEACTIVATE_BEFORE_DELETE"));
        deactivate("/api/v1/inventory/suppliers", unused);
        mvc.perform(delete("/api/v1/inventory/suppliers/" + unused).with(user(HOSPITAL, "inventory.read"))).andExpect(status().isForbidden());
        // Another hospital cannot see it, so cannot delete it.
        mvc.perform(delete("/api/v1/inventory/suppliers/" + unused).with(user(UUID.randomUUID(), "inventory.master.manage")))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/inventory/suppliers/" + unused).with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Supplier deleted successfully."));
        assertThat(rows("suppliers", unused)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where aggregate_id = ?::uuid and payload::text like '%SUPPLIER_DELETED%'",
                Long.class, unused)).isEqualTo(1);
    }

    @Test
    void unusedInactiveItemIsRemoved() throws Exception {
        // The quiet period is off in this context (0 s); DeletionGuardTest covers it.
        String unused = create("/api/v1/inventory/items", """
                {"code":"%s","name":"Wrong item","category":"CONSUMABLE","unitOfMeasure":"NOS","reorderLevel":1,"gstPercent":5}""".formatted(code("IT")));
        deactivate("/api/v1/inventory/items", unused);
        mvc.perform(delete("/api/v1/inventory/items/" + unused).with(MANAGER)).andExpect(status().isOk());
        assertThat(rows("inventory_items", unused)).isZero();
    }
}

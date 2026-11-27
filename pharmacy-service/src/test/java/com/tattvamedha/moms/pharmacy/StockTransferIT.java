package com.tattvamedha.moms.pharmacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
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

/** Phase 9: stock transfers between pharmacy stores against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class StockTransferIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("staffId", UUID.randomUUID().toString())
                        .claim("username", "deleter"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static String code() {
        return "D" + (System.nanoTime() % 1_000_000);
    }

    String create(String path, String manage, String body) throws Exception {
        String json = mvc.perform(post(path).with(user(HOSPITAL, manage)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    /** Deactivates the record and moves its last change outside the deletion quiet period. */
    void deactivate(String path, String manage, String table, String id) throws Exception {
        mvc.perform(patch(path + "/" + id + "/status").with(user(HOSPITAL, manage)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Created by mistake\"}")).andExpect(status().isOk());
        jdbc.update("UPDATE " + table + " SET updated_at = now() - interval '10 minutes' WHERE id = ?::uuid", id);
    }

    /** Lifecycle checks shared by every master: permission, hospital scope, active, quiet period. */
    void commonRules(String path, String manage, String deleteCode, String table, String id) throws Exception {
        mvc.perform(delete(path + "/" + id).with(user(HOSPITAL, manage))).andExpect(status().isForbidden());
        mvc.perform(delete(path + "/" + id).with(user(HOSPITAL, deleteCode)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("DEACTIVATE_BEFORE_DELETE"));
        mvc.perform(patch(path + "/" + id + "/status").with(user(HOSPITAL, manage)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Created by mistake\"}")).andExpect(status().isOk());
        mvc.perform(delete(path + "/" + id).with(user(HOSPITAL, deleteCode)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("RECENTLY_CHANGED"));
        jdbc.update("UPDATE " + table + " SET updated_at = now() - interval '10 minutes' WHERE id = ?::uuid", id);
        mvc.perform(delete(path + "/" + id).with(user(OTHER_HOSPITAL, deleteCode))).andExpect(status().isNotFound());
    }

    int count(String table, String id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE id = ?::uuid", Integer.class, id);
    }

    static final String STORES = "/api/v1/pharmacy/stores";

    String store(UUID hospital) throws Exception {
        String json = mvc.perform(post(STORES).with(user(hospital, "pharmacy.store.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code() + "\",\"name\":\"Store " + code() + "\",\"storeType\":\"OPD\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    UUID batch(UUID hospital, String storeId, int qty) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO medicine_batches (id, tenant_id, hospital_id, store_id, medicine_id, medicine_name, batch_number, expiry_date,
                  quantity_on_hand, unit_cost, mrp, selling_price, gst_percent, received_at, created_at, updated_at)
                VALUES (?, ?, ?, ?::uuid, ?, 'Paracetamol 500', ?, current_date + 365, ?, 1, 2, 2, 12, now(), now(), now())""",
                id, TENANT, hospital, storeId, UUID.randomUUID(), "B" + code(), qty);
        return id;
    }

    org.springframework.test.web.servlet.ResultActions transfer(UUID batch, String target, int qty, String key, String... auth) throws Exception {
        var req = post("/api/v1/pharmacy/batches/" + batch + "/transfers").with(user(HOSPITAL, auth.length == 0 ? new String[]{"pharmacy.stock.manage"} : auth))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetStoreId\":\"" + target + "\",\"quantity\":" + qty + ",\"reason\":\"Ward top-up\"}");
        if (key != null) {
            req = req.header("Idempotency-Key", key);
        }
        return mvc.perform(req);
    }

    int onHand(Object batchId) {
        return jdbc.queryForObject("SELECT quantity_on_hand FROM medicine_batches WHERE id = ?::uuid", Integer.class, batchId.toString());
    }

    @Test
    void transferMovesStockOnceWithALedgerEntryOnEachSide() throws Exception {
        String main = store(HOSPITAL);
        String ward = store(HOSPITAL);
        UUID source = batch(HOSPITAL, main, 10);

        transfer(source, ward, 4, null, "pharmacy.read").andExpect(status().isForbidden());
        transfer(source, main, 4, null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SAME_STORE_TRANSFER"));
        transfer(source, ward, 11, null).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        transfer(source, store(OTHER_HOSPITAL), 1, null).andExpect(status().isNotFound());

        String key = "transfer-" + UUID.randomUUID();
        String json = transfer(source, ward, 4, key).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source.quantityOnHand").value(6))
                .andExpect(jsonPath("$.data.destination.quantityOnHand").value(4))
                .andReturn().getResponse().getContentAsString();
        String transferId = JsonPath.read(json, "$.data.transferId");
        String dest = JsonPath.read(json, "$.data.destination.id");
        // A retried request with the same key does not move stock again.
        transfer(source, ward, 4, key).andExpect(status().isOk()).andExpect(jsonPath("$.data.transferId").value(transferId));
        assertThat(onHand(source)).isEqualTo(6);
        assertThat(onHand(dest)).isEqualTo(4);
        assertThat(jdbc.queryForList("SELECT transaction_type || ':' || quantity || ':' || balance_after FROM stock_transactions"
                + " WHERE reference_type = 'TRANSFER' AND reference_id = ?::uuid ORDER BY quantity", String.class, transferId))
                .containsExactly("TRANSFER_OUT:-4:6", "TRANSFER_IN:4:4");

        // The rest moves into the same destination batch; the source is exhausted and cannot be transferred again.
        transfer(source, ward, 6, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.destination.id").value(dest))
                .andExpect(jsonPath("$.data.source.status").value("EXHAUSTED"));
        assertThat(onHand(dest)).isEqualTo(10);
        transfer(source, ward, 1, null).andExpect(jsonPath("$.code").value("BATCH_NOT_TRANSFERABLE"));
        mvc.perform(get("/api/v1/pharmacy/batches/" + dest + "/ledger").with(user(HOSPITAL, "pharmacy.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(2));
    }
}

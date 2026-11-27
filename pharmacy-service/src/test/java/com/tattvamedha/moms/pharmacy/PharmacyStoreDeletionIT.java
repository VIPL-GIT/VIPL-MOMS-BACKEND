package com.tattvamedha.moms.pharmacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

/** Phase 9: conditional permanent deletion of pharmacy stores against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PharmacyStoreDeletionIT {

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

    static final String PATH = "/api/v1/pharmacy/stores";
    static final String MANAGE = "pharmacy.store.manage";
    static final String DELETE = "pharmacy.store.delete";

    String store() throws Exception {
        return create(PATH, MANAGE, "{\"code\":\"" + code() + "\",\"name\":\"Store " + code() + "\",\"storeType\":\"OPD\"}");
    }

    UUID policy(String storeId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO stock_policies (id, tenant_id, hospital_id, store_id, medicine_id, medicine_name, reorder_level, created_at, updated_at)
                VALUES (?, ?, ?, ?::uuid, ?, 'Paracetamol 500', 10, now(), now())""", id, TENANT, HOSPITAL, storeId, UUID.randomUUID());
        return id;
    }

    @Test
    void storeWithoutStockIsDeletedStoreThatHeldStockIsKept() throws Exception {
        String used = store();
        commonRules(PATH, MANAGE, DELETE, "pharmacy_stores", used);
        jdbc.update("""
                INSERT INTO medicine_batches (id, tenant_id, hospital_id, store_id, medicine_id, medicine_name, batch_number, expiry_date,
                  quantity_on_hand, unit_cost, mrp, selling_price, gst_percent, received_at, created_at, updated_at)
                VALUES (?, ?, ?, ?::uuid, ?, 'Paracetamol 500', 'B1', current_date + 365, 0, 1, 2, 2, 12, now(), now(), now())""",
                UUID.randomUUID(), TENANT, HOSPITAL, used, UUID.randomUUID());
        mvc.perform(delete(PATH + "/" + used).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PHARMACY_STORE_HAS_STOCK"));
        assertThat(count("pharmacy_stores", used)).isEqualTo(1);

        String unused = store();
        UUID policy = policy(unused);
        deactivate(PATH, MANAGE, "pharmacy_stores", unused);
        mvc.perform(delete(PATH + "/" + unused).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("PHARMACY_STORE_DELETED"));
        assertThat(count("pharmacy_stores", unused)).isZero();
        assertThat(count("stock_policies", policy.toString())).isZero();
    }
}

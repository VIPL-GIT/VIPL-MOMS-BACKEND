package com.tattvamedha.moms.laboratory;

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

/** Phase 9: conditional permanent deletion of laboratory tests and parameters against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class LaboratoryMasterDeletionIT {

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

    static final String TESTS = "/api/v1/laboratory/tests";
    static final String PARAMS = "/api/v1/laboratory/parameters";
    static final String MANAGE = "laboratory.master.manage";
    static final String DELETE = "laboratory.master.delete";

    String test() throws Exception {
        return create(TESTS, MANAGE, "{\"code\":\"" + code() + "\",\"name\":\"Deletion test\",\"serviceId\":\"" + UUID.randomUUID()
                + "\",\"section\":\"BIOCHEMISTRY\",\"specimenType\":\"SERUM\",\"turnaroundHours\":4}");
    }

    String param(String testId) throws Exception {
        return create(PARAMS, MANAGE, "{\"testDefinitionId\":\"" + testId + "\",\"code\":\"" + code()
                + "\",\"name\":\"Glucose\",\"unit\":\"mg/dL\",\"resultType\":\"NUMERIC\",\"sortOrder\":1}");
    }

    String order(String testId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lab_orders (id, tenant_id, hospital_id, clinical_order_id, clinical_order_number, encounter_id, patient_id,
                  patient_name, service_id, service_name, priority, ordered_at, created_at, updated_at, test_definition_id)
                VALUES (?, ?, ?, ?, 'ORD-DEL-1', ?, ?, 'Test patient', ?, 'Glucose', 'ROUTINE', now(), now(), now(), ?::uuid)""",
                id, TENANT, HOSPITAL, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), testId);
        return id.toString();
    }

    @Test
    void unusedTestAndParameterAreDeletedUsedOnesAreKept() throws Exception {
        String testId = test();
        String paramId = param(testId);
        commonRules(PARAMS, MANAGE, DELETE, "lab_test_parameters", paramId);

        // A parameter with recorded results is kept.
        String orderId = order(testId);
        jdbc.update("""
                INSERT INTO lab_results (id, tenant_id, hospital_id, lab_order_id, parameter_id, parameter_name, numeric_value, flag, created_at, updated_at)
                VALUES (?, ?, ?, ?::uuid, ?::uuid, 'Glucose', 95, 'NORMAL', now(), now())""", UUID.randomUUID(), TENANT, HOSPITAL, orderId, paramId);
        mvc.perform(delete(PARAMS + "/" + paramId).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_PARAMETER_IN_USE"));
        assertThat(count("lab_test_parameters", paramId)).isEqualTo(1);

        // A test that was ordered is kept.
        deactivate(TESTS, MANAGE, "lab_test_definitions", testId);
        mvc.perform(delete(TESTS + "/" + testId).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_TEST_IN_USE"));

        // A never-used test: parameters first, then the test.
        String fresh = test();
        String freshParam = param(fresh);
        commonRules(TESTS, MANAGE, DELETE, "lab_test_definitions", fresh);
        mvc.perform(delete(TESTS + "/" + fresh).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_TEST_HAS_PARAMETERS"));
        deactivate(PARAMS, MANAGE, "lab_test_parameters", freshParam);
        mvc.perform(delete(PARAMS + "/" + freshParam).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("LAB_PARAMETER_DELETED"));
        mvc.perform(delete(TESTS + "/" + fresh).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("LAB_TEST_DELETED"));
        assertThat(count("lab_test_definitions", fresh)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE payload::text LIKE ?", Integer.class,
                "%LAB_TEST_DEFINITION_DELETED%")).isGreaterThanOrEqualTo(1);
    }
}

package com.tattvamedha.moms.admission;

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

/** Phase 9: conditional permanent deletion of wards against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class WardDeletionIT {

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

    static final String PATH = "/api/v1/admissions/wards";
    static final String MANAGE = "admission.ward.manage";
    static final String DELETE = "admission.ward.delete";

    String ward() throws Exception {
        return create(PATH, MANAGE, "{\"code\":\"" + code() + "\",\"name\":\"Ward " + code() + "\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\"}");
    }

    UUID bed(String wardId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ward_beds (id, tenant_id, hospital_id, ward_id, bed_id, bed_number, created_at, updated_at)
                VALUES (?, ?, ?, ?::uuid, ?, ?, now(), now())""", id, TENANT, HOSPITAL, wardId, UUID.randomUUID(), code());
        return id;
    }

    UUID admission(String wardId, UUID bed) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO admissions (id, tenant_id, hospital_id, admission_number, patient_id, patient_name, admission_type,
                  admission_source, admitting_doctor_id, admitting_doctor_name, attending_doctor_id, attending_doctor_name,
                  department_id, ward_id, admitted_at, provisional_diagnosis, created_at, updated_at, current_bed_id)
                VALUES (?, ?, ?, ?, ?, 'Test patient', 'ELECTIVE', 'OPD', ?, 'Dr A', ?, 'Dr A', ?, ?::uuid, now(), 'Observation',
                  now(), now(), ?)""", id, TENANT, HOSPITAL, "ADM-" + code(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), wardId, bed);
        return id;
    }

    @Test
    void wardWithUnusedBedsIsDeletedWardThatHadPatientsIsKept() throws Exception {
        String used = ward();
        UUID usedBed = bed(used);
        commonRules(PATH, MANAGE, DELETE, "wards", used);
        admission(used, usedBed);
        mvc.perform(delete(PATH + "/" + used).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WARD_IN_USE"));
        assertThat(count("wards", used)).isEqualTo(1);
        assertThat(count("ward_beds", usedBed.toString())).isEqualTo(1);

        // A bed of this ward that held a patient admitted elsewhere also keeps the ward.
        String moved = ward();
        UUID movedBed = bed(moved);
        admission(used, movedBed);
        deactivate(PATH, MANAGE, "wards", moved);
        mvc.perform(delete(PATH + "/" + moved).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WARD_BEDS_IN_USE"));

        String unused = ward();
        UUID unusedBed = bed(unused);
        deactivate(PATH, MANAGE, "wards", unused);
        mvc.perform(delete(PATH + "/" + unused).with(user(HOSPITAL, DELETE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("WARD_DELETED"));
        assertThat(count("wards", unused)).isZero();
        assertThat(count("ward_beds", unusedBed.toString())).isZero();
    }
}

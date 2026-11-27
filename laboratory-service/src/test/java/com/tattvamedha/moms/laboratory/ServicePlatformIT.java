package com.tattvamedha.moms.laboratory;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Runs against a real PostgreSQL database (set MOMS_IT_DB_URL, e.g. jdbc:postgresql://localhost:5432/it_laboratory_service).
 * Verifies Flyway migrations, Hibernate schema validation, the standard response envelope, validation errors,
 * and tenant/hospital isolation (IDOR protection) for Lab test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ServicePlatformIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "it-user")
                        .claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities).map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    @Test
    void createReadAndIsolateLabTestDefinition() throws Exception {
        String body = "{" + "\"code\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"name\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"serviceId\":\"11111111-1111-1111-1111-111111111111\"" + "," + "\"section\":\"HAEMATOLOGY\"" + "," + "\"specimenType\":\"WHOLE_BLOOD\"" + "}";
        var created = mvc.perform(post("/api/v1/laboratory/tests")
                        .with(user(HOSPITAL_A, "laboratory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.hospitalId").value(HOSPITAL_A.toString()))
                .andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");

        mvc.perform(get("/api/v1/laboratory/tests/" + id).with(user(HOSPITAL_A, "laboratory.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));

        // Same tenant, different hospital: must not be visible (reported as not found, not forbidden).
        mvc.perform(get("/api/v1/laboratory/tests/" + id).with(user(HOSPITAL_B, "laboratory.read")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        // Hospital-scoped user cannot switch hospitals by header.
        mvc.perform(get("/api/v1/laboratory/tests/" + id).header("X-Hospital-Id", HOSPITAL_B.toString())
                        .with(user(HOSPITAL_A, "laboratory.read")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_ACCESS_VIOLATION"));
    }

    @Test
    void rejectsMissingPermissionAndInvalidBody() throws Exception {
        String body = "{" + "\"code\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"name\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"serviceId\":\"11111111-1111-1111-1111-111111111111\"" + "," + "\"section\":\"HAEMATOLOGY\"" + "," + "\"specimenType\":\"WHOLE_BLOOD\"" + "}";
        mvc.perform(post("/api/v1/laboratory/tests").with(user(HOSPITAL_A, "unrelated.permission"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/laboratory/tests").with(user(HOSPITAL_A, "laboratory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsAnonymous() throws Exception {
        mvc.perform(get("/api/v1/laboratory/tests")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}

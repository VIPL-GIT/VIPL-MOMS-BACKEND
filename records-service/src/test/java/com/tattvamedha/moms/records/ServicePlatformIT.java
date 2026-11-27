package com.tattvamedha.moms.records;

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
 * Runs against a real PostgreSQL database (set MOMS_IT_DB_URL, e.g. jdbc:postgresql://localhost:5432/it_records_service).
 * Verifies Flyway migrations, Hibernate schema validation, the standard response envelope, validation errors,
 * and tenant/hospital isolation (IDOR protection) for Clinical document.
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
    void createReadAndIsolateClinicalDocument() throws Exception {
        String body = "{" + "\"patientId\":\"11111111-1111-1111-1111-111111111111\"" + "," + "\"documentType\":\"DISCHARGE_SUMMARY\"" + "," + "\"source\":\"INTERNAL\"" + "," + "\"title\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"documentDate\":\"2026-01-15\"" + "," + "\"storageKey\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"contentType\":\"application/pdf\"" + "," + "\"sizeBytes\":1" + "," + "\"sha256\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"" + "}";
        var created = mvc.perform(post("/api/v1/records/documents")
                        .with(user(HOSPITAL_A, "records.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.hospitalId").value(HOSPITAL_A.toString()))
                .andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");

        mvc.perform(get("/api/v1/records/documents/" + id).with(user(HOSPITAL_A, "records.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));

        // Same tenant, different hospital: must not be visible (reported as not found, not forbidden).
        mvc.perform(get("/api/v1/records/documents/" + id).with(user(HOSPITAL_B, "records.read")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        // Hospital-scoped user cannot switch hospitals by header.
        mvc.perform(get("/api/v1/records/documents/" + id).header("X-Hospital-Id", HOSPITAL_B.toString())
                        .with(user(HOSPITAL_A, "records.read")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOSPITAL_ACCESS_VIOLATION"));
    }

    @Test
    void rejectsMissingPermissionAndInvalidBody() throws Exception {
        String body = "{" + "\"patientId\":\"11111111-1111-1111-1111-111111111111\"" + "," + "\"documentType\":\"DISCHARGE_SUMMARY\"" + "," + "\"source\":\"INTERNAL\"" + "," + "\"title\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"documentDate\":\"2026-01-15\"" + "," + "\"storageKey\":\"" + ("T" + System.nanoTime() % 100000) + "\"" + "," + "\"contentType\":\"application/pdf\"" + "," + "\"sizeBytes\":1" + "," + "\"sha256\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"" + "}";
        mvc.perform(post("/api/v1/records/documents").with(user(HOSPITAL_A, "unrelated.permission"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/records/documents").with(user(HOSPITAL_A, "records.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    /** Phase 15: allergy, problem and alert lists are per patient, never the whole organisation's. */
    @Test
    void patientRecordListsRequireAPatient() throws Exception {
        for (String list : java.util.List.of("allergies", "problems", "alerts")) {
            mvc.perform(get("/api/v1/records/" + list).with(user(HOSPITAL_A, "records.read")))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PATIENT_REQUIRED"));
            mvc.perform(get("/api/v1/records/" + list).param("patientId", UUID.randomUUID().toString()).with(user(HOSPITAL_A, "records.read")))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void rejectsAnonymous() throws Exception {
        mvc.perform(get("/api/v1/records/documents")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}

package com.tattvamedha.moms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Telemedicine store-and-forward files (TELE_ATTACHMENT): uploaded by referring or hub staff, never opened directly
 * (telemedicine-service checks the referral), and read by the owning service over the internal API only for the
 * right owner and organisation. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class TeleAttachmentFilesIT {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("moms-tele-attachments-it");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.files.storage-root", ROOT::toString);
        r.add("moms.files.cleanup-initial-delay-ms", () -> "86400000");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean PatientSelfAccess selfAccess;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "it-user"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor patientApp() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("username", "patient").claim("roles", List.of("PATIENT")))
                .authorities(new SimpleGrantedAuthority("patient.self"));
    }

    static RequestPostProcessor service(UUID hospital) {
        var token = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        return req -> {
            req.addHeader("X-Tenant-Id", TENANT.toString());
            req.addHeader("X-Hospital-Id", hospital.toString());
            return token.postProcessRequest(req);
        };
    }

    static byte[] pdf() {
        return "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n".getBytes();
    }

    private String upload(String category, UUID owner, String name, byte[] bytes, RequestPostProcessor who, int expected) throws Exception {
        String body = mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                        .param("category", category).param("ownerId", owner.toString()).with(who))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return expected == 201 || expected == 200 ? JsonPath.read(body, "$.data.id") : body;
    }

    private void internal(String path, String json, UUID hospital) throws Exception {
        mvc.perform(post("/api/v1/files/internal/" + path).with(service(hospital)).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }

    private String fileStatus(String fileId) {
        return jdbc.queryForObject("SELECT status FROM file_objects WHERE id = ?::uuid", String.class, fileId);
    }

    @Test
    void teleAttachmentsAreReadOnlyThroughTheOwningService() throws Exception {
        UUID referral = UUID.randomUUID();
        UUID patient = UUID.randomUUID();
        var medicalOfficer = user(HOSPITAL_A, "treatment.encounter.manage", "treatment.read", "records.read");
        var receptionist = user(HOSPITAL_A, "appointment.read");

        upload("TELE_ATTACHMENT", referral, "ecg.pdf", pdf(), receptionist, 403);
        String fileId = upload("TELE_ATTACHMENT", referral, "ecg.pdf", pdf(), medicalOfficer, 201);
        internal(fileId + "/attach", "{\"category\":\"TELE_ATTACHMENT\",\"ownerId\":\"%s\",\"subjectPatientId\":\"%s\"}".formatted(referral, patient), HOSPITAL_A);
        internal(fileId + "/confirm", "{\"ownerId\":\"%s\"}".formatted(referral), HOSPITAL_A);

        // Nobody opens it directly, not even the uploader's hospital or a hub (another hospital).
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(medicalOfficer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(user(HOSPITAL_B, "appointment.consult", "treatment.read"))).andExpect(status().isForbidden());

        // The owning service reads it for the right owner only.
        byte[] bytes = mvc.perform(get("/api/v1/files/internal/{id}/content", fileId).param("category", "TELE_ATTACHMENT")
                        .param("ownerId", referral.toString()).with(service(HOSPITAL_B)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(bytes).isEqualTo(pdf());
        mvc.perform(get("/api/v1/files/internal/{id}/content", fileId).param("category", "TELE_ATTACHMENT")
                        .param("ownerId", UUID.randomUUID().toString()).with(service(HOSPITAL_B)))
                .andExpect(status().isNotFound());
        // Staff tokens cannot use the internal API; other categories are not readable through it.
        mvc.perform(get("/api/v1/files/internal/{id}/content", fileId).param("category", "TELE_ATTACHMENT")
                        .param("ownerId", referral.toString()).with(medicalOfficer))
                .andExpect(status().isForbidden());
        UUID labOrder = UUID.randomUUID();
        String lab = upload("LAB_ATTACHMENT", labOrder, "cbc.pdf", pdf(), user(HOSPITAL_A, "laboratory.result.enter"), 201);
        internal(lab + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(labOrder), HOSPITAL_A);
        mvc.perform(get("/api/v1/files/internal/{id}/content", lab).param("category", "LAB_ATTACHMENT")
                        .param("ownerId", labOrder.toString()).with(service(HOSPITAL_A)))
                .andExpect(status().isNotFound());
    }
}

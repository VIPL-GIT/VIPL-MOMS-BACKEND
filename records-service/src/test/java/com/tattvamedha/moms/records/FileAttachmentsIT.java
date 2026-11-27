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
 * Phase 17: laboratory, imaging and billing attachments in the central store; safe linking (confirm after the
 * owner's save, undo after a failed save); release to the patient only after the report is released; EXIF-rotated
 * photos stored upright. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class FileAttachmentsIT {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("moms-attachments-it");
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
    void diagnosticAttachmentsFollowTheirDepartmentAndReachThePatientOnlyAfterRelease() throws Exception {
        UUID labOrder = UUID.randomUUID();
        UUID patient = UUID.randomUUID();
        var labTech = user(HOSPITAL_A, "laboratory.read", "laboratory.result.enter");
        var receptionist = user(HOSPITAL_A, "appointment.read", "healthcare.consumer.read");

        // Only lab staff may upload lab attachments.
        upload("LAB_ATTACHMENT", labOrder, "cbc.pdf", pdf(), receptionist, 403);
        String fileId = upload("LAB_ATTACHMENT", labOrder, "cbc.pdf", pdf(), labTech, 201);

        internal(fileId + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\",\"subjectPatientId\":\"%s\"}".formatted(labOrder, patient), HOSPITAL_A);
        internal(fileId + "/confirm", "{\"ownerId\":\"%s\"}".formatted(labOrder), HOSPITAL_A);
        assertThat(fileStatus(fileId)).isEqualTo("ATTACHED");

        // Lab staff and treating doctors in the same hospital see it; reception does not; another hospital does not.
        mvc.perform(get("/api/v1/files").param("category", "LAB_ATTACHMENT").param("ownerId", labOrder.toString()).with(labTech))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(fileId))
                .andExpect(jsonPath("$.data[0].originalFilename").value("cbc.pdf"));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(user(HOSPITAL_A, "treatment.read"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/files").param("category", "LAB_ATTACHMENT").param("ownerId", labOrder.toString()).with(receptionist))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FILE_ACCESS_DENIED"));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(user(HOSPITAL_B, "laboratory.read"))).andExpect(status().isForbidden());

        // The patient: nothing before the report is released, the file after it.
        when(selfAccess.links()).thenReturn(List.of(new PatientSelfAccess.Link(patient, TENANT)));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(patientApp())).andExpect(status().isNotFound());
        internal("release-to-patient", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\",\"patientId\":\"%s\"}".formatted(labOrder, patient), HOSPITAL_A);
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(patientApp())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/files").param("category", "LAB_ATTACHMENT").param("ownerId", labOrder.toString()).with(patientApp()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        // ...and only their own: another patient's account gets nothing.
        when(selfAccess.links()).thenReturn(List.of(new PatientSelfAccess.Link(UUID.randomUUID(), TENANT)));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(patientApp())).andExpect(status().isNotFound());

        // Imaging and billing attachments: their own departments only.
        UUID imagingOrder = UUID.randomUUID();
        String report = upload("IMAGING_ATTACHMENT", imagingOrder, "ct-report.pdf", pdf(), user(HOSPITAL_A, "radiology.report.write"), 201);
        internal(report + "/attach", "{\"category\":\"IMAGING_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(imagingOrder), HOSPITAL_A);
        mvc.perform(get("/api/v1/files/{id}/content", report).with(user(HOSPITAL_A, "radiology.read"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/{id}/content", report).with(user(HOSPITAL_A, "laboratory.read"))).andExpect(status().isForbidden());

        UUID invoice = UUID.randomUUID();
        upload("BILLING_ATTACHMENT", invoice, "receipt.pdf", pdf(), labTech, 403);
        String receipt = upload("BILLING_ATTACHMENT", invoice, "receipt.pdf", pdf(), user(HOSPITAL_A, "billing.payment.collect", "billing.read"), 201);
        internal(receipt + "/attach", "{\"category\":\"BILLING_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(invoice), HOSPITAL_A);
        mvc.perform(get("/api/v1/files/{id}/content", receipt).with(user(HOSPITAL_A, "billing.read"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/{id}/content", receipt).with(user(HOSPITAL_A, "treatment.read"))).andExpect(status().isForbidden());
        // Billing files are never released to the patient app this way.
        mvc.perform(post("/api/v1/files/internal/release-to-patient").with(service(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"BILLING_ATTACHMENT\",\"ownerId\":\"%s\",\"patientId\":\"%s\"}".formatted(invoice, patient)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void aFailedOwnerSaveUndoesTheLinkButNeverAConfirmedOne() throws Exception {
        UUID owner = UUID.randomUUID();
        var tech = user(HOSPITAL_A, "laboratory.result.enter");
        String fileId = upload("LAB_ATTACHMENT", owner, "a.pdf", pdf(), tech, 201);

        internal(fileId + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        // Linking twice is harmless (a retried request).
        internal(fileId + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        assertThat(fileStatus(fileId)).isEqualTo("ATTACHED");

        // The owning service's save rolled back: the link is undone and the file waits for a retry or clean-up.
        internal(fileId + "/release", "{\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        assertThat(fileStatus(fileId)).isEqualTo("PENDING");

        // Retried and committed: confirmed links survive a late "undo" (e.g. a duplicate message).
        internal(fileId + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        internal(fileId + "/confirm", "{\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        internal(fileId + "/release", "{\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        assertThat(fileStatus(fileId)).isEqualTo("ATTACHED");

        // Another record cannot confirm or undo it.
        mvc.perform(post("/api/v1/files/internal/" + fileId + "/release").with(service(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":\"%s\"}".formatted(UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity());

        // A link never confirmed for over an hour is reported on the storage overview (not deleted).
        String stale = upload("LAB_ATTACHMENT", owner, "b.pdf", pdf(), tech, 201);
        internal(stale + "/attach", "{\"category\":\"LAB_ATTACHMENT\",\"ownerId\":\"%s\"}".formatted(owner), HOSPITAL_A);
        jdbc.update("UPDATE file_objects SET attached_at = now() - interval '2 hours' WHERE id = ?::uuid", stale);
        mvc.perform(get("/api/v1/files/storage/overview").with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("username", "platform"))
                        .authorities(new SimpleGrantedAuthority("files.storage.view"), new SimpleGrantedAuthority("files.settings.platform.manage"))))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data.unconfirmedLinks")).longValue())
                        .isGreaterThanOrEqualTo(1));
        assertThat(fileStatus(stale)).isEqualTo("ATTACHED");
    }

    @Test
    void sidewaysPhonePhotosAreStoredUpright() throws Exception {
        // A 40 x 20 JPEG whose EXIF says "rotate 90° clockwise to display" (orientation 6).
        java.awt.image.BufferedImage stored = new java.awt.image.BufferedImage(40, 20, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(stored, "jpeg", jpeg);
        byte[] plain = jpeg.toByteArray();
        byte[] tiff = {'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0};
        int len = 2 + 6 + tiff.length;
        java.io.ByteArrayOutputStream withExif = new java.io.ByteArrayOutputStream();
        withExif.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, (byte) (len >> 8), (byte) len, 'E', 'x', 'i', 'f', 0, 0});
        withExif.writeBytes(tiff);
        withExif.write(plain, 2, plain.length - 2);

        UUID patient = UUID.randomUUID();
        String body = mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "phone.jpg", "image/jpeg", withExif.toByteArray()))
                        .param("category", "PATIENT_PHOTO").param("ownerId", patient.toString())
                        .with(user(HOSPITAL_A, "healthcare.consumer.update")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(body, "$.data.imageWidth")).isEqualTo(20);
        assertThat((Integer) JsonPath.read(body, "$.data.imageHeight")).isEqualTo(40);

        // Clinical attachments are never altered: the same file as a lab attachment keeps its bytes.
        String clinical = mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "scan.jpg", "image/jpeg", withExif.toByteArray()))
                        .param("category", "LAB_ATTACHMENT").param("ownerId", UUID.randomUUID().toString())
                        .with(user(HOSPITAL_A, "laboratory.result.enter")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(clinical, "$.data.imageWidth")).isEqualTo(40);
    }
}

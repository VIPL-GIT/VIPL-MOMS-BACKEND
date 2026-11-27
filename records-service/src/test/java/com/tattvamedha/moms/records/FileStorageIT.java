package com.tattvamedha.moms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.records.files.FileService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Central file storage against real PostgreSQL and a real (temporary) storage directory: uploads, content checks,
 * live settings, viewing rules across organisations and hospitals, linking to records, clean-up, and clinical
 * documents backed by stored files. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class FileStorageIT {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("moms-files-it");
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
    static final UUID OTHER_TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired FileService files;

    static JwtRequestPostProcessor user(UUID tenant, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "it-user")
                        .claim("roles", List.of("STAFF")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor fixedUser(UUID userId, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(userId.toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "it-user"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static RequestPostProcessor service(UUID tenant, UUID hospital) {
        var token = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        return req -> {
            req.addHeader("X-Tenant-Id", tenant.toString());
            if (hospital != null) req.addHeader("X-Hospital-Id", hospital.toString());
            return token.postProcessRequest(req);
        };
    }

    static JwtRequestPostProcessor platformAdmin() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("username", "platform"))
                .authorities(List.of(new SimpleGrantedAuthority("files.settings.platform.manage"),
                        new SimpleGrantedAuthority("files.storage.view")));
    }

    static byte[] png(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x += 7) for (int y = 0; y < h; y += 5) img.setRGB(x, y, (x * 31 + y * 17) & 0xFFFFFF);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static byte[] noisyPng(int w, int h) throws Exception {
        java.util.Random random = new java.util.Random(7);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) img.setRGB(x, y, random.nextInt(0xFFFFFF));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static byte[] pdf() {
        return "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n".getBytes();
    }

    private String upload(String category, UUID owner, String name, byte[] bytes, RequestPostProcessor who, int expected) throws Exception {
        var r = mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                        .param("category", category).param("ownerId", owner.toString()).with(who))
                .andExpect(status().is(expected)).andReturn();
        return r.getResponse().getContentAsString();
    }

    private String uploadedId(String category, UUID owner, String name, byte[] bytes, RequestPostProcessor who) throws Exception {
        return JsonPath.read(upload(category, owner, name, bytes, who, 201), "$.data.id");
    }

    private String attach(String fileId, String category, UUID owner, UUID tenant, UUID hospital, int expected) throws Exception {
        return mvc.perform(post("/api/v1/files/internal/" + fileId + "/attach").with(service(tenant, hospital))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"" + category + "\",\"ownerId\":\"" + owner + "\"}"))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void photosAreStoredOutsideTheDatabaseCheckedByContentAndShownOnlyToTheRightPeople() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID uploader = UUID.randomUUID();
        byte[] photo = png(800, 600);

        // Limits come from the database (defaults: 5 MB photos, 4 MB others) and are worded for people.
        mvc.perform(get("/api/v1/files/rules").with(user(TENANT, HOSPITAL_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories.PATIENT_PHOTO.maxMegabytes").value(5))
                .andExpect(jsonPath("$.data.categories.PATIENT_PHOTO.hint").value("JPG, PNG or WebP. Maximum 5 MB."))
                .andExpect(jsonPath("$.data.categories.PATIENT_DOCUMENT.hint").value("JPG, PNG, WebP or PDF. Maximum 4 MB."));

        // Upload needs the permission that edits patients.
        upload("PATIENT_PHOTO", patient, "me.png", photo, user(TENANT, HOSPITAL_A, "billing.read"), 403);
        String id = JsonPath.read(upload("PATIENT_PHOTO", patient, "../../etc/me.png", photo,
                fixedUser(uploader, HOSPITAL_A, "healthcare.consumer.update"), 201), "$.data.id");

        // Bytes on disk under the storage root (organisation/category/owner), metadata in PostgreSQL, no content in the DB.
        String key = jdbc.queryForObject("select storage_key from file_objects where id = ?::uuid", String.class, id);
        assertThat(key).startsWith(TENANT + "/patients/" + patient + "/profile/").endsWith(".png").doesNotContain("..");
        assertThat(Files.readAllBytes(ROOT.resolve(key))).isEqualTo(photo);
        assertThat(jdbc.queryForObject("select original_filename from file_objects where id = ?::uuid", String.class, id)).isEqualTo("me.png");
        assertThat(jdbc.queryForObject("select image_width from file_objects where id = ?::uuid", Integer.class, id)).isEqualTo(800);
        assertThat(jdbc.queryForObject("select thumbnail_key from file_objects where id = ?::uuid", String.class, id)).isNotNull();

        // Before it is linked to the patient only the uploader sees it.
        mvc.perform(get("/api/v1/files/" + id + "/content").with(fixedUser(uploader, HOSPITAL_A, "healthcare.consumer.update")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/" + id + "/content").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isNotFound());

        // Linking: wrong kind, wrong record and another organisation are all refused.
        attach(id, "STAFF_PHOTO", patient, TENANT, HOSPITAL_A, 422);
        attach(id, "PATIENT_PHOTO", UUID.randomUUID(), TENANT, HOSPITAL_A, 422);
        attach(id, "PATIENT_PHOTO", patient, OTHER_TENANT, null, 404);
        attach(id, "PATIENT_PHOTO", patient, TENANT, HOSPITAL_A, 200);
        mvc.perform(post("/api/v1/files/internal/" + id + "/attach").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.update"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"PATIENT_PHOTO\",\"ownerId\":\"" + patient + "\"}"))
                .andExpect(status().isForbidden());

        // Care staff of the organisation see it; others with no patient permission, or another organisation, do not.
        byte[] served = mvc.perform(get("/api/v1/files/" + id + "/content").with(user(TENANT, HOSPITAL_B, "appointment.read")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(served).isEqualTo(photo);
        mvc.perform(get("/api/v1/files/" + id + "/content").with(user(TENANT, HOSPITAL_A, "billing.read")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to view this document."));
        mvc.perform(get("/api/v1/files/" + id + "/content").with(user(OTHER_TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isNotFound());
        byte[] thumb = mvc.perform(get("/api/v1/files/" + id + "/content").param("thumbnail", "true")
                        .with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(thumb)).getWidth()).isLessThanOrEqualTo(256);
        mvc.perform(get("/api/v1/files/" + UUID.randomUUID() + "/content").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("The requested file is no longer available."));

        // Retiring (photo replaced) keeps it for the retention period, then clean-up removes the bytes.
        mvc.perform(post("/api/v1/files/internal/" + id + "/retire").with(service(TENANT, HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ownerId\":\"" + patient + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/" + id + "/content").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isNotFound());
        assertThat(Files.exists(ROOT.resolve(key))).isTrue();
        files.cleanup(Instant.now().plus(31, ChronoUnit.DAYS));
        assertThat(Files.exists(ROOT.resolve(key))).isFalse();
        assertThat(jdbc.queryForObject("select status from file_objects where id = ?::uuid", String.class, id)).isEqualTo("DELETED");
    }

    @Test
    void wrongTypesAndOversizedFilesAreRefusedAndSettingsChangesApplyAtOnce() throws Exception {
        UUID patient = UUID.randomUUID();
        var editor = user(TENANT, HOSPITAL_A, "healthcare.consumer.update");

        // Content decides, not the name: text called .png, and a program called .jpg, are refused.
        String body = upload("PATIENT_PHOTO", patient, "photo.png", "not an image".getBytes(), editor, 422);
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("FILE_TYPE_NOT_ALLOWED");
        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo("Please choose a supported image (JPG, PNG or WebP).");
        upload("PATIENT_PHOTO", patient, "photo.jpg", new byte[] {'M', 'Z', 0, 0, 1, 2, 3}, editor, 422);
        // A PDF is not a photo.
        upload("PATIENT_PHOTO", patient, "photo.pdf", pdf(), editor, 422);

        // Platform: photos limited to 1 MB; the next upload is checked against it straight away.
        mvc.perform(put("/api/v1/files/settings/PLATFORM").with(platformAdmin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxMegabytes\":{\"PROFILE_PHOTO\":1}}"))
                .andExpect(status().isOk());
        byte[] big = noisyPng(1200, 1200);
        assertThat(big.length).isGreaterThan(1_048_576);
        body = upload("PATIENT_PHOTO", patient, "big.png", big, editor, 422);
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("FILE_TOO_LARGE");
        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo("Profile photos must be 1 MB or smaller.");
        assertThat(jdbc.queryForObject("select count(*) from file_upload_failures where tenant_id = ? and reason_code = 'FILE_TOO_LARGE'",
                Integer.class, TENANT)).isGreaterThanOrEqualTo(1);

        // A hospital may be stricter, never looser; field-level messages say why.
        var hospitalAdmin = user(TENANT, HOSPITAL_A, "files.settings.hospital.manage");
        mvc.perform(put("/api/v1/files/settings/HOSPITAL").param("hospitalId", HOSPITAL_A.toString()).with(hospitalAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxMegabytes\":{\"MEDICAL_DOCUMENT\":9},\"allowedImageTypes\":[\"image/gif\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FILE_SETTINGS_INVALID"))
                .andExpect(jsonPath("$.errors[?(@.field=='maxMegabytes.MEDICAL_DOCUMENT')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field=='allowedImageTypes')]").exists());
        mvc.perform(put("/api/v1/files/settings/HOSPITAL").param("hospitalId", HOSPITAL_A.toString()).with(hospitalAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"allowedImageTypes\":[\"image/jpeg\"]}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/rules").with(user(TENANT, HOSPITAL_A)))
                .andExpect(jsonPath("$.data.categories.STAFF_PHOTO.hint").value("JPG. Maximum 1 MB."));
        mvc.perform(get("/api/v1/files/rules").with(user(TENANT, HOSPITAL_B)))
                .andExpect(jsonPath("$.data.categories.STAFF_PHOTO.hint").value("JPG, PNG or WebP. Maximum 1 MB."));
        // A hospital administrator cannot change another hospital's rules, nor the platform's.
        mvc.perform(put("/api/v1/files/settings/HOSPITAL").param("hospitalId", HOSPITAL_B.toString()).with(hospitalAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/files/settings/PLATFORM").with(hospitalAdmin).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/files/settings/HOSPITAL/history").param("hospitalId", HOSPITAL_A.toString()).with(hospitalAdmin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));

        // Back to defaults for the other tests.
        mvc.perform(put("/api/v1/files/settings/PLATFORM").with(platformAdmin()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/v1/files/settings/HOSPITAL").param("hospitalId", HOSPITAL_A.toString()).with(hospitalAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        // Storage overview: platform administrators see the location, others never do.
        mvc.perform(get("/api/v1/files/storage/overview").with(platformAdmin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.location").value(ROOT.toString()))
                .andExpect(jsonPath("$.data.healthy").value(true));
        mvc.perform(get("/api/v1/files/storage/overview").with(user(TENANT, HOSPITAL_A, "files.storage.view")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.location").doesNotExist());
    }

    @Test
    void clinicalDocumentsUseStoredFilesAndStayWithinTheirHospital() throws Exception {
        UUID patient = UUID.randomUUID();
        var clinician = user(TENANT, HOSPITAL_A, "records.manage", "records.read");
        String fileId = uploadedId("PATIENT_DOCUMENT", patient, "discharge.pdf", pdf(), clinician);

        String doc = mvc.perform(post("/api/v1/records/documents").with(clinician).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","documentType":"DISCHARGE_SUMMARY","source":"INTERNAL","title":"Discharge",
                                 "documentDate":"2026-01-15","confidential":true,"fileId":"%s"}""".formatted(patient, fileId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.storageKey").value("file:" + fileId))
                .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.data.sizeBytes").value(pdf().length))
                .andReturn().getResponse().getContentAsString();
        String docId = JsonPath.read(doc, "$.data.id");

        // The file is now attached, confidential, and visible only in its hospital to records readers.
        assertThat(jdbc.queryForObject("select status || '|' || confidential from file_objects where id = ?::uuid", String.class, fileId))
                .isEqualTo("ATTACHED|true");
        mvc.perform(get("/api/v1/files/" + fileId + "/content").with(user(TENANT, HOSPITAL_A, "records.read")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/files/" + fileId + "/content").with(user(TENANT, HOSPITAL_B, "records.read")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/files/" + fileId + "/content").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isForbidden());

        // Editing the title keeps the file; a file uploaded for another patient cannot be used.
        mvc.perform(put("/api/v1/records/documents/" + docId).with(clinician).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","documentType":"DISCHARGE_SUMMARY","source":"INTERNAL","title":"Discharge (final)",
                                 "documentDate":"2026-01-15","confidential":true}""".formatted(patient)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.storageKey").value("file:" + fileId));
        String otherPatientsFile = uploadedId("PATIENT_DOCUMENT", UUID.randomUUID(), "x.pdf", pdf(), clinician);
        mvc.perform(post("/api/v1/records/documents").with(clinician).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","documentType":"LAB_REPORT","source":"INTERNAL","title":"Lab",
                                 "documentDate":"2026-01-15","fileId":"%s"}""".formatted(patient, otherPatientsFile)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("FILE_WRONG_RECORD"));
        // No file at all is refused politely.
        mvc.perform(post("/api/v1/records/documents").with(clinician).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","documentType":"LAB_REPORT","source":"INTERNAL","title":"Lab","documentDate":"2026-01-15"}"""
                                .formatted(patient)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DOCUMENT_FILE_REQUIRED"));

        // Clinical files are never removed by clean-up, even when retired.
        mvc.perform(post("/api/v1/files/internal/" + fileId + "/retire").with(service(TENANT, HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ownerId\":\"" + patient + "\"}"))
                .andExpect(status().isOk());
        files.cleanup(Instant.now().plus(400, ChronoUnit.DAYS));
        assertThat(jdbc.queryForObject("select status from file_objects where id = ?::uuid", String.class, fileId)).isEqualTo("RETIRED");

        // An upload never linked to a record is removed after the pending retention; the uploader may also cancel one.
        String abandoned = uploadedId("PATIENT_DOCUMENT", patient, "draft.pdf", pdf(), clinician);
        String cancelled = uploadedId("PATIENT_DOCUMENT", patient, "oops.pdf", pdf(), fixedUser(UUID.fromString(
                "00000000-0000-0000-0000-00000000000a"), HOSPITAL_A, "records.manage"));
        mvc.perform(delete("/api/v1/files/" + cancelled).with(fixedUser(UUID.fromString("00000000-0000-0000-0000-00000000000a"),
                HOSPITAL_A, "records.manage"))).andExpect(status().isOk());
        files.cleanup(Instant.now().plus(25, ChronoUnit.HOURS));
        assertThat(jdbc.queryForObject("select status from file_objects where id = ?::uuid", String.class, abandoned)).isEqualTo("DELETED");
        assertThat(jdbc.queryForObject("select status from file_objects where id = ?::uuid", String.class, cancelled)).isEqualTo("DELETED");
    }
}

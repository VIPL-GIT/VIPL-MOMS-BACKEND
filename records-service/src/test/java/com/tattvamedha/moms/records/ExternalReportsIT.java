package com.tattvamedha.moms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Phase 18: organisation logos need no hospital (and no organisation selected for a platform administrator), and
 * patients upload reports from outside diagnostic centres to their own record; doctors review them, the label "not
 * verified by this hospital" stays, and staff without clinical access cannot open them. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ExternalReportsIT {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("moms-external-it");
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
    static final UUID HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean PatientSelfAccess selfAccess;

    UUID patient;

    @BeforeEach
    void links() {
        patient = UUID.randomUUID();
        when(selfAccess.links()).thenReturn(List.of(new PatientSelfAccess.Link(patient, TENANT)));
        when(selfAccess.require(any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            if (id.equals(patient)) {
                return new PatientSelfAccess.Link(patient, TENANT);
            }
            throw new ResourceNotFoundException("PATIENT_NOT_FOUND", "This patient is not linked to your app.");
        });
    }

    static RequestPostProcessor staff(UUID tenant, UUID hospital, String... authorities) {
        return jwt().jwt(j -> {
                    j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString()).claim("username", "it-staff");
                    if (hospital != null) {
                        j.claim("hospitalId", hospital.toString());
                    }
                })
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static RequestPostProcessor prime() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("primeSuperAdmin", true).claim("username", "platform"))
                .authorities(new SimpleGrantedAuthority("tenant.update"));
    }

    static RequestPostProcessor patientApp(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("username", "patient").claim("roles", List.of("PATIENT")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static byte[] pdf() {
        return "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n".getBytes();
    }

    static byte[] png() {
        return new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R', 0, 0, 0, 1, 0, 0, 0, 1, 8, 2,
                0, 0, 0, (byte) 0x90, 'w', 'S', (byte) 0xDE, 0, 0, 0, 0x0C, 'I', 'D', 'A', 'T', 8, (byte) 0xD7, 'c', (byte) 0xF8,
                (byte) 0xCF, (byte) 0xC0, 0, 0, 3, 1, 1, 0, 0x18, (byte) 0xDD, (byte) 0x8D, (byte) 0xB0, 0, 0, 0, 0, 'I', 'E', 'N', 'D',
                (byte) 0xAE, 'B', '`', (byte) 0x82};
    }

    String upload(String category, UUID owner, byte[] bytes, RequestPostProcessor who, int expected) throws Exception {
        String body = mvc.perform(multipart("/api/v1/files").file(new MockMultipartFile("file", "report.pdf", "application/octet-stream", bytes))
                        .param("category", category).param("ownerId", owner.toString()).with(who))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return expected == 201 ? JsonPath.read(body, "$.data.id") : body;
    }

    @Test
    void organisationLogoBelongsToTheOrganisationNotAHospital() throws Exception {
        // Platform administrator: no organisation or hospital selected at the top of the page.
        String id = upload("TENANT_LOGO", TENANT, png(), prime(), 201);
        assertThat(jdbc.queryForObject("SELECT tenant_id FROM file_objects WHERE id = ?::uuid", UUID.class, id)).isEqualTo(TENANT);
        assertThat(jdbc.queryForObject("SELECT hospital_id FROM file_objects WHERE id = ?::uuid", UUID.class, id)).isNull();

        // The organisation's own administrator, while working in a hospital: still stored for the organisation only.
        String own = upload("TENANT_LOGO", TENANT, png(), staff(TENANT, HOSPITAL, "tenant.update"), 201);
        assertThat(jdbc.queryForObject("SELECT hospital_id FROM file_objects WHERE id = ?::uuid", UUID.class, own)).isNull();

        // Never another organisation's logo, and never without the permission.
        upload("TENANT_LOGO", OTHER_TENANT, png(), staff(TENANT, null, "tenant.update"), 403);
        upload("TENANT_LOGO", TENANT, png(), staff(TENANT, null, "hospital.read"), 403);
        // The hospital logo still requires its own permission and organisation.
        upload("HOSPITAL_LOGO", HOSPITAL, png(), staff(TENANT, HOSPITAL, "tenant.update"), 403);
    }

    @Test
    void patientUploadsAnOutsideReportAndDoctorsReviewItWithoutVerifyingIt() throws Exception {
        // Without the upload permission (old sign-in) or for an unlinked patient: refused.
        upload("EXTERNAL_REPORT", patient, pdf(), patientApp("patient.self.read"), 403);
        upload("EXTERNAL_REPORT", UUID.randomUUID(), pdf(), patientApp("patient.self.read", "patient.self.upload"), 404);

        String fileId = upload("EXTERNAL_REPORT", patient, pdf(), patientApp("patient.self.read", "patient.self.upload"), 201);
        String report = """
                {"patientId":"%s","category":"XRAY","title":"Chest X-ray PA view","investigationType":"X-ray chest",
                 "diagnosticCenter":"City Scan Centre","reportDate":"%s","orderingDoctor":"Dr. Outside","notes":"Taken during travel",
                 "fileId":"%s"}""".formatted(patient, LocalDate.now().minusDays(3), fileId);
        String created = mvc.perform(post("/api/v1/records/me/external-reports").with(patientApp("patient.self.read", "patient.self.upload"))
                        .contentType(MediaType.APPLICATION_JSON).content(report))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("External medical report uploaded successfully."))
                .andExpect(jsonPath("$.data.source").value("PATIENT_UPLOADED"))
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.data.label").value("Patient-uploaded external report — not verified by this hospital."))
                .andReturn().getResponse().getContentAsString();
        String reportId = JsonPath.read(created, "$.data.id");
        assertThat(jdbc.queryForObject("SELECT hospital_id FROM external_diagnostic_reports WHERE id = ?::uuid", UUID.class, reportId)).isNull();
        assertThat(jdbc.queryForObject("SELECT status FROM file_objects WHERE id = ?::uuid", String.class, fileId)).isEqualTo("ATTACHED");
        // The same file cannot become a second report.
        mvc.perform(post("/api/v1/records/me/external-reports").with(patientApp("patient.self.read", "patient.self.upload"))
                .contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().is4xxClientError());

        // The patient sees it, with the file.
        mvc.perform(get("/api/v1/records/me/external-reports").with(patientApp("patient.self.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(reportId));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(patientApp("patient.self.read"))).andExpect(status().isOk());

        // A doctor of the organisation sees and opens it, and records a review note.
        RequestPostProcessor doctor = staff(TENANT, HOSPITAL, "treatment.read", "treatment.encounter.manage", "records.read");
        mvc.perform(get("/api/v1/records/external-reports").param("patientId", patient.toString()).with(doctor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].diagnosticCenter").value("City Scan Centre"));
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(doctor)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/records/external-reports/{id}/reviews", reportId).with(doctor).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Reviewed: no consolidation. Repeat X-ray here if symptoms persist.\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.note").value(org.hamcrest.Matchers.startsWith("Reviewed")));
        mvc.perform(get("/api/v1/records/external-reports").param("patientId", patient.toString()).with(doctor))
                .andExpect(jsonPath("$.data[0].status").value("REVIEWED"))
                .andExpect(jsonPath("$.data[0].source").value("PATIENT_UPLOADED"))
                .andExpect(jsonPath("$.data[0].label").value("Patient-uploaded external report — not verified by this hospital."));
        mvc.perform(get("/api/v1/records/external-reports/{id}/reviews", reportId).with(doctor))
                .andExpect(jsonPath("$.data.length()").value(1));

        // Billing staff and another organisation cannot see it; a receptionist cannot review it.
        RequestPostProcessor billing = staff(TENANT, HOSPITAL, "billing.read");
        mvc.perform(get("/api/v1/records/external-reports").param("patientId", patient.toString()).with(billing)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(billing)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/files/{id}/content", fileId).with(staff(OTHER_TENANT, UUID.randomUUID(), "treatment.read")))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/records/external-reports/{id}/reviews", reportId).with(staff(TENANT, HOSPITAL, "records.read"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}")).andExpect(status().isForbidden());

        // Entered in error: hidden from the patient, kept (with the file) for the record.
        mvc.perform(post("/api/v1/records/external-reports/{id}/entered-in-error", reportId).with(staff(TENANT, HOSPITAL, "records.manage", "records.read"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Wrong patient\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/records/me/external-reports").with(patientApp("patient.self.read")))
                .andExpect(jsonPath("$.data.length()").value(0));
        assertThat(jdbc.queryForObject("SELECT status FROM file_objects WHERE id = ?::uuid", String.class, fileId)).isEqualTo("ATTACHED");
    }
}

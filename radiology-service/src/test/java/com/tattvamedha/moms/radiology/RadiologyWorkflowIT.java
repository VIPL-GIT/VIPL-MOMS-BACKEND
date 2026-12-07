package com.tattvamedha.moms.radiology;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Phase 17: the whole imaging path a technician and two radiologists walk through, with the rules that stopped it
 * before: technicians cannot report, unverified findings stay inside radiology, a radiologist cannot verify their
 * own report without the self-verify permission, released reports are amended (never overwritten) and their files
 * are released to the patient. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class RadiologyWorkflowIT {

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

    @Autowired MockMvc mvc;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @MockitoBean FileReferenceClient files;

    static JwtRequestPostProcessor staff(UUID staffId, String name, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString())
                        .claim("staffId", staffId.toString())
                        .claim("username", name)
                        .claim("name", name))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static RequestPostProcessor clinic() {
        var token = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        return req -> {
            req.addHeader("X-Tenant-Id", TENANT.toString());
            req.addHeader("X-Hospital-Id", HOSPITAL.toString());
            req.addHeader("Idempotency-Key", UUID.randomUUID().toString());
            return token.postProcessRequest(req);
        };
    }

    final JwtRequestPostProcessor technician = staff(UUID.randomUUID(), "tst-rad-tech", "radiology.read", "radiology.study.perform", "healthcare.consumer.read");
    final UUID radiologistA = UUID.randomUUID();
    final JwtRequestPostProcessor reporter = staff(radiologistA, "tst-rad-a", "radiology.read", "radiology.study.perform", "radiology.report.write", "radiology.report.verify");
    final JwtRequestPostProcessor verifier = staff(UUID.randomUUID(), "tst-rad-b", "radiology.read", "radiology.report.write", "radiology.report.verify");
    final JwtRequestPostProcessor doctor = staff(UUID.randomUUID(), "tst-doc", "treatment.read", "radiology.read");

    private String order(UUID patient) throws Exception {
        return order(patient, UUID.randomUUID());
    }

    private String order(UUID patient, UUID serviceId) throws Exception {
        UUID clinical = UUID.randomUUID();
        mvc.perform(post("/api/v1/radiology/internal/orders").with(clinic()).contentType(MediaType.APPLICATION_JSON).content("""
                {"clinicalOrderId":"%s","orderNumber":"CO-%d","encounterId":"%s","patientId":"%s","patientName":"Test Patient",
                 "patientUhid":"UH-TEST","serviceId":"%s","serviceName":"Chest X-ray","priority":"ROUTINE","orderedAt":"%s"}"""
                        .formatted(clinical, System.nanoTime() % 100000, UUID.randomUUID(), patient, serviceId, Instant.now())))
                .andExpect(status().isOk());
        String list = mvc.perform(get("/api/v1/radiology/orders").param("status", "ORDERED").param("q", "Test Patient").with(technician))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.List<String> ids = JsonPath.read(list, "$.data.content[?(@.clinicalOrderId == '%s')].id".formatted(clinical));
        return ids.get(0);
    }

    private String step(String id, String action, String json, JwtRequestPostProcessor who, int expected) throws Exception {
        return mvc.perform(post("/api/v1/radiology/orders/{id}/" + action, id).with(who).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void technicianPerformsRadiologistsReportVerifyAndAmend() throws Exception {
        UUID patient = UUID.randomUUID();
        String id = order(patient);
        String at = Instant.now().plus(1, ChronoUnit.HOURS).toString();

        // Scheduling needs a room (the form now asks for it); then performed with technical notes.
        step(id, "schedule", "{\"scheduledAt\":\"%s\"}".formatted(at), technician, 400);
        step(id, "schedule", "{\"scheduledAt\":\"%s\",\"roomName\":\"X-ray 1\"}".formatted(at), technician, 200);
        // Phase 20: the PACS link is opened by doctors, so only https:// addresses are stored.
        step(id, "perform", "{\"pacsUrl\":\"http://pacs.example/view\"}", technician, 400);
        step(id, "perform", "{\"pacsUrl\":\"javascript:alert(1)\"}", technician, 400);
        String performed = step(id, "perform", "{\"technicianNotes\":\"Patient could not raise left arm; AP view only.\"}", technician, 200);
        org.assertj.core.api.Assertions.assertThat((String) JsonPath.read(performed, "$.data.status")).isEqualTo("PERFORMED");
        org.assertj.core.api.Assertions.assertThat((String) JsonPath.read(performed, "$.data.technicianNotes")).startsWith("Patient could not");

        // A technician has no report authority.
        step(id, "report", "{\"findings\":\"x\",\"impression\":\"y\"}", technician, 403);

        // Radiologist A writes the report; outside the reporting team the draft text is hidden, in lists and in detail.
        step(id, "report", "{\"findings\":\"Clear lung fields.\",\"impression\":\"No acute disease.\"}", reporter, 200);
        mvc.perform(get("/api/v1/radiology/orders").param("status", "REPORTED").param("q", "Test Patient").with(technician))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[?(@.id == '%s')]".formatted(id)).isNotEmpty())
                .andExpect(jsonPath("$.data.content[?(@.id == '%s')].findings".formatted(id)).isEmpty()); // empty fields left out (6 Dec 2026)
        mvc.perform(get("/api/v1/radiology/orders/{id}", id).with(doctor)).andExpect(jsonPath("$.data.findings").doesNotExist());
        mvc.perform(get("/api/v1/radiology/orders/{id}", id).with(verifier)).andExpect(jsonPath("$.data.findings").value("Clear lung fields."))
                .andExpect(jsonPath("$.data.reporterName").value("tst-rad-a"));

        // Radiologist A cannot verify their own report; B can. Release makes the files visible to the patient.
        mvc.perform(post("/api/v1/radiology/orders/{id}/verify", id).with(reporter)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_VERIFICATION_NOT_ALLOWED"));
        verify(files, never()).releaseToPatient(any(), any(), any(), any());
        // The setting is read by the reporting team; only hospital.report-verification.manage changes it.
        mvc.perform(get("/api/v1/radiology/settings/report-verification").with(reporter)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.secondPersonRequired").value(true)).andExpect(jsonPath("$.data.area").value("IMAGING"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/radiology/settings/report-verification")
                        .with(reporter).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"Single radiologist\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/radiology/orders/{id}/verify", id).with(verifier)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VERIFIED"));
        verify(files).releaseToPatient(any(), eq("IMAGING_ATTACHMENT"), eq(UUID.fromString(id)), eq(patient));
        mvc.perform(get("/api/v1/radiology/orders/{id}", id).with(doctor)).andExpect(jsonPath("$.data.impression").value("No acute disease."));

        // A released report is amended, not edited: the old text is kept with the reason.
        step(id, "report", "{\"findings\":\"x\",\"impression\":\"y\"}", reporter, 409);
        step(id, "amend", "{\"findings\":\"Clear lung fields. Small left effusion.\",\"impression\":\"Small left pleural effusion.\"}", verifier, 400);
        step(id, "amend", "{\"findings\":\"Clear lung fields. Small left effusion.\",\"impression\":\"Small left pleural effusion.\",\"reason\":\"Effusion missed on first read\"}", technician, 403);
        step(id, "amend", "{\"findings\":\"Clear lung fields. Small left effusion.\",\"impression\":\"Small left pleural effusion.\",\"reason\":\"Effusion missed on first read\"}", verifier, 200);
        mvc.perform(get("/api/v1/radiology/orders/{id}/amendments", id).with(doctor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].previousImpression").value("No acute disease."))
                .andExpect(jsonPath("$.data[0].impression").value("Small left pleural effusion."))
                .andExpect(jsonPath("$.data[0].reason").value("Effusion missed on first read"));

        // Phase 23: the summary source carries the current (amended) verified impression; staff tokens cannot read it.
        String enc = jdbc.queryForObject("select encounter_id::text from imaging_orders where id = ?::uuid", String.class, id);
        mvc.perform(get("/api/v1/radiology/internal/summary-source?encounterIds=" + enc).with(clinic()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.data[0].impression").value("Small left pleural effusion."));
        mvc.perform(get("/api/v1/radiology/internal/summary-source?encounterIds=" + enc).with(doctor)).andExpect(status().isForbidden());
    }

    /** Phase 20: an imaging order placed before its examination was configured gets the modality once it is set up. */
    @Test
    void orderPlacedBeforeTheExaminationIsConfiguredIsLinked() throws Exception {
        UUID serviceId = UUID.randomUUID();
        String id = order(UUID.randomUUID(), serviceId);
        mvc.perform(get("/api/v1/radiology/orders/{id}", id).with(technician)).andExpect(jsonPath("$.data.modality").doesNotExist());
        mvc.perform(post("/api/v1/radiology/examinations").with(staff(UUID.randomUUID(), "tst-rad-admin", "radiology.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"USG-" + System.nanoTime() % 10000 + "\",\"name\":\"Ultrasound abdomen\",\"serviceId\":\"" + serviceId
                                + "\",\"modality\":\"ULTRASOUND\",\"durationMinutes\":20}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/radiology/orders/{id}", id).with(technician)).andExpect(jsonPath("$.data.modality").value("ULTRASOUND"));
    }

    /** Phase 18: Scheduled → In progress → Performed, and the doctor's patient-record view of imaging reports. */
    @Test
    void studyGoesInProgressBeforePerformedAndDoctorsFindReleasedReports() throws Exception {
        UUID patient = UUID.randomUUID();
        String id = order(patient);
        step(id, "schedule", "{\"scheduledAt\":\"%s\",\"roomName\":\"Room R-1 · X-ray 1\"}".formatted(Instant.now().plus(1, ChronoUnit.HOURS)), technician, 200);
        // Only radiology technicians start a study; a doctor cannot.
        mvc.perform(post("/api/v1/radiology/orders/{id}/start", id).with(doctor)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/radiology/orders/{id}/start", id).with(technician)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.starterName").value("tst-rad-tech"))
                .andExpect(jsonPath("$.data.startedAt").exists());
        // Started twice or rescheduled while in progress: refused.
        mvc.perform(post("/api/v1/radiology/orders/{id}/start", id).with(technician)).andExpect(status().isConflict());
        step(id, "schedule", "{\"scheduledAt\":\"%s\",\"roomName\":\"X-ray 2\"}".formatted(Instant.now().plus(2, ChronoUnit.HOURS)), technician, 409);
        mvc.perform(get("/api/v1/radiology/orders").param("status", "IN_PROGRESS").param("q", "Test Patient").with(technician))
                .andExpect(jsonPath("$.data.content[?(@.id == '%s')]".formatted(id)).exists());
        String performed = step(id, "perform", "{}", technician, 200);
        org.assertj.core.api.Assertions.assertThat((String) JsonPath.read(performed, "$.data.status")).isEqualTo("PERFORMED");

        // The doctor's patient record lists the study (newest first) without draft text until it is released.
        step(id, "report", "{\"findings\":\"Normal heart size.\",\"impression\":\"Normal chest.\"}", reporter, 200);
        JwtRequestPostProcessor treatingDoctor = staff(UUID.randomUUID(), "tst-doc-2", "treatment.read");
        mvc.perform(get("/api/v1/radiology/patients/{p}/reports", patient).with(treatingDoctor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].findings").doesNotExist());
        step(id, "verify", "", verifier, 200);
        mvc.perform(get("/api/v1/radiology/patients/{p}/reports", patient).with(treatingDoctor))
                .andExpect(jsonPath("$.data.content[0].impression").value("Normal chest."))
                .andExpect(jsonPath("$.data.content[0].status").value("VERIFIED"));
        // IPD ward round: every imaging step reaches the ordering doctor's list, each step as its own event.
        String clinical = jdbc.queryForObject("select clinical_order_id::text from imaging_orders where id = ?::uuid", String.class, id);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForList(
                "select payload->>'departmentStatus' from outbox_events where destination_service='treatment-service' and payload->>'clinicalOrderId' = ?",
                String.class, clinical)).contains("SCHEDULED", "IN_PROGRESS", "PERFORMED", "AWAITING_VERIFICATION", "VERIFIED");
        // Staff without radiology or clinical access cannot list a patient's imaging.
        mvc.perform(get("/api/v1/radiology/patients/{p}/reports", patient).with(staff(UUID.randomUUID(), "tst-bill", "billing.read")))
                .andExpect(status().isForbidden());
    }

    @Test
    void attachmentsFollowTheReportState() throws Exception {
        UUID patient = UUID.randomUUID();
        String id = order(patient);
        UUID scan = UUID.randomUUID();

        // Before release: technicians may attach and remove supporting files.
        step(id, "attachments", "{\"fileId\":\"%s\"}".formatted(scan), technician, 200);
        verify(files).attach(any(), eq(scan), eq("IMAGING_ATTACHMENT"), eq(UUID.fromString(id)), eq(patient));
        mvc.perform(delete("/api/v1/radiology/orders/{id}/attachments/{f}", id, scan).with(technician)).andExpect(status().isOk());
        verify(files).retire(any(), eq(scan), eq(UUID.fromString(id)));
        step(id, "attachments", "{}", technician, 400);
        step(id, "attachments", "{\"fileId\":\"%s\"}".formatted(UUID.randomUUID()), doctor, 403);

        // After release: only a verifier may add (and it reaches the patient); nobody removes.
        step(id, "schedule", "{\"scheduledAt\":\"%s\",\"roomName\":\"CT\"}".formatted(Instant.now().plus(1, ChronoUnit.HOURS)), technician, 200);
        step(id, "perform", "{}", technician, 200);
        step(id, "report", "{\"findings\":\"f\",\"impression\":\"i\"}", reporter, 200);
        mvc.perform(post("/api/v1/radiology/orders/{id}/verify", id).with(verifier)).andExpect(status().isOk());
        UUID late = UUID.randomUUID();
        step(id, "attachments", "{\"fileId\":\"%s\"}".formatted(late), technician, 403);
        step(id, "attachments", "{\"fileId\":\"%s\"}".formatted(late), verifier, 200);
        mvc.perform(delete("/api/v1/radiology/orders/{id}/attachments/{f}", id, late).with(verifier)).andExpect(status().isConflict());
    }
}

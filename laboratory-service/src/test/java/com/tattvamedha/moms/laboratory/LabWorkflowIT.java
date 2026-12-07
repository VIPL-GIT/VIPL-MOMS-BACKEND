package com.tattvamedha.moms.laboratory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Flow F against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class LabWorkflowIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID TECHNICIAN = UUID.randomUUID();
    static final UUID PATHOLOGIST = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.tattvamedha.moms.common.files.FileReferenceClient files;

    static JwtRequestPostProcessor user(UUID staffId, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString()).claim("username", "u-" + staffId))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "treatment-service"))
                .authorities(java.util.List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
    }

    /**
     * Phase 20: an LFT order that arrives before the LFT panel is configured is not stuck: once the test is set up it
     * is linked, and result entry shows every component of the panel.
     */
    @Test
    void orderPlacedBeforeTheTestIsConfiguredIsLinkedAndShowsThePanel() throws Exception {
        UUID serviceId = UUID.randomUUID();
        UUID clinicalOrder = UUID.randomUUID();
        String incoming = """
                {"clinicalOrderId":"%s","orderNumber":"ORD-2026-0000LF","encounterId":"%s","patientId":"%s","patientName":"TEST Patient LFT",
                 "patientUhid":"UHID-TEST-LFT","serviceId":"%s","serviceCode":"LAB-LFT","serviceName":"Liver function test",
                 "priority":"ROUTINE","orderedAt":"2026-11-26T05:00:00Z"}""".formatted(clinicalOrder, UUID.randomUUID(), UUID.randomUUID(), serviceId);
        mvc.perform(post("/api/v1/laboratory/internal/orders").with(service()).header("Idempotency-Key", "order:" + clinicalOrder)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(incoming))
                .andExpect(status().isOk());
        String orderId = jdbc.queryForObject("select id::text from lab_orders where clinical_order_id = ?", String.class, clinicalOrder);
        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/result-form").with(user(TECHNICIAN, "laboratory.result.enter")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.problemCode").value("TEST_NOT_CONFIGURED"))
                .andExpect(jsonPath("$.data.parameters.length()").value(0));

        // The laboratory configures the LFT panel (synthetic development ranges) ...
        var test = mvc.perform(post("/api/v1/laboratory/tests").with(user(TECHNICIAN, "laboratory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"LFT-" + System.nanoTime() % 10000 + "\",\"name\":\"Liver function test\",\"serviceId\":\"" + serviceId
                                + "\",\"section\":\"BIOCHEMISTRY\",\"specimenType\":\"SERUM\",\"turnaroundHours\":6}"))
                .andExpect(status().isCreated()).andReturn();
        String testId = JsonPath.read(test.getResponse().getContentAsString(), "$.data.id");
        // ... the waiting order is linked at once ...
        assertThat(jdbc.queryForObject("select test_definition_id::text from lab_orders where id = ?::uuid", String.class, orderId)).isEqualTo(testId);
        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/result-form").with(user(TECHNICIAN, "laboratory.result.enter")))
                .andExpect(jsonPath("$.data.problemCode").value("NO_ACTIVE_PARAMETERS"));
        String bil = param(testId, "TBIL", "Total bilirubin", "mg/dL", "0.2", "1.2", null, null, 1);
        String alt = param(testId, "ALT", "ALT (SGPT)", "U/L", "7", "56", null, null, 2);
        String ast = param(testId, "AST", "AST (SGOT)", "U/L", "10", "40", null, null, 3);
        // ... and result entry lists every component of the panel, in order.
        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/result-form").with(user(TECHNICIAN, "laboratory.result.enter")))
                .andExpect(jsonPath("$.data.problemCode").doesNotExist())
                .andExpect(jsonPath("$.data.parameters[*].id").value(org.hamcrest.Matchers.contains(bil, alt, ast)));
        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/result-form").with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/collect").with(user(TECHNICIAN, "laboratory.sample.collect"))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/receive").with(user(TECHNICIAN, "laboratory.result.enter"))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/results").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"results\":[{\"parameterId\":\"" + bil + "\",\"numericValue\":0.8},{\"parameterId\":\"" + alt
                                + "\",\"numericValue\":30},{\"parameterId\":\"" + ast + "\",\"numericValue\":72}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.results.length()").value(3))
                .andExpect(jsonPath("$.data.results[2].flag").value("HIGH"));

        // Report verification setting: two people by default ...
        String settings = "/api/v1/laboratory/settings/report-verification";
        mvc.perform(get(settings).with(user(TECHNICIAN, "laboratory.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(true))
                .andExpect(jsonPath("$.data.configured").value(false));
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/verify").with(user(TECHNICIAN, "laboratory.result.verify")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_VERIFICATION_NOT_ALLOWED"));
        // ... only the hospital setting permission changes it, and a reason is required ...
        mvc.perform(put(settings).with(user(TECHNICIAN, "laboratory.result.verify")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"Single pathologist at night\"}"))
                .andExpect(status().isForbidden());
        UUID admin = UUID.randomUUID();
        mvc.perform(put(settings).with(user(admin, "hospital.report-verification.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        try {
            mvc.perform(put(settings).with(user(admin, "hospital.report-verification.manage")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"secondPersonRequired\":false,\"reason\":\"Single pathologist at night\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(false))
                    .andExpect(jsonPath("$.data.configured").value(true))
                    .andExpect(jsonPath("$.data.reason").value("Single pathologist at night"));
            // ... then the person who entered the results may verify them, and the audit trail says so.
            mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/verify").with(user(TECHNICIAN, "laboratory.result.verify")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.released").value(true));
            assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%LAB_RESULTS_VERIFIED%' "
                    + "and payload::text like '%entered and verified by the same person%'", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%REPORT_VERIFICATION_SETTING_CHANGED%' "
                    + "and payload::text like '%two people -> one person%'", Integer.class)).isEqualTo(1);
        } finally {
            // Back to the default for the other tests of this hospital.
            mvc.perform(put(settings).with(user(admin, "hospital.report-verification.manage")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"secondPersonRequired\":true,\"reason\":\"Second pathologist available again\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(true));
        }
    }

    @Test
    void orderToVerifiedReport() throws Exception {
        UUID serviceId = UUID.randomUUID();
        var test = mvc.perform(post("/api/v1/laboratory/tests").with(user(TECHNICIAN, "laboratory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"CBC-" + System.nanoTime() % 10000 + "\",\"name\":\"Complete blood count\",\"serviceId\":\"" + serviceId
                                + "\",\"section\":\"HAEMATOLOGY\",\"specimenType\":\"WHOLE_BLOOD\",\"turnaroundHours\":4}"))
                .andExpect(status().isCreated()).andReturn();
        String testId = JsonPath.read(test.getResponse().getContentAsString(), "$.data.id");
        String hb = param(testId, "HB", "Haemoglobin", "g/dL", "12.0", "15.5", "7.0", "20.0", 1);
        String wbc = param(testId, "WBC", "Total leucocyte count", "10^3/uL", "4.0", "11.0", "2.0", "30.0", 2);

        UUID clinicalOrder = UUID.randomUUID();
        String incoming = """
                {"clinicalOrderId":"%s","orderNumber":"ORD-2026-000001","encounterId":"%s","patientId":"%s","patientName":"Sita Devi",
                 "patientUhid":"UHID-2026-000777","serviceId":"%s","serviceCode":"LAB-CBC","serviceName":"Complete blood count",
                 "priority":"URGENT","orderedAt":"2026-11-06T05:00:00Z"}""".formatted(clinicalOrder, UUID.randomUUID(), UUID.randomUUID(), serviceId);
        for (int i = 0; i < 2; i++) { // redelivery must not duplicate
            mvc.perform(post("/api/v1/laboratory/internal/orders").with(service()).header("Idempotency-Key", "order:" + clinicalOrder)
                            .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                            .contentType(MediaType.APPLICATION_JSON).content(incoming))
                    .andExpect(status().isOk());
        }
        String orderId = jdbc.queryForObject("select id::text from lab_orders where clinical_order_id = ?", String.class, clinicalOrder);
        assertThat(jdbc.queryForObject("select count(*) from lab_orders where clinical_order_id = ?", Integer.class, clinicalOrder)).isEqualTo(1);

        // Results cannot be entered before the sample is received.
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/results").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[{\"parameterId\":\"" + hb + "\",\"numericValue\":13}]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_WORKFLOW_TRANSITION"));

        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/collect").with(user(TECHNICIAN, "laboratory.sample.collect")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.specimenNumber").exists());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/reject-sample").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Haemolysed\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ORDERED"))
                .andExpect(jsonPath("$.data.rejectionCount").value(1));
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/collect").with(user(TECHNICIAN, "laboratory.sample.collect")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/receive").with(user(TECHNICIAN, "laboratory.result.enter")))
                .andExpect(status().isOk());

        // Incomplete results rejected; complete set flags values against configured ranges.
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/results").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[{\"parameterId\":\"" + hb + "\",\"numericValue\":13}]}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("RESULTS_INCOMPLETE"));
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/results").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"results\":[{\"parameterId\":\"" + hb + "\",\"numericValue\":6.2},{\"parameterId\":\"" + wbc + "\",\"numericValue\":12.5}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.results[0].flag").value("CRITICAL_LOW"))
                .andExpect(jsonPath("$.data.results[1].flag").value("HIGH"))
                .andExpect(jsonPath("$.data.order.criticalResult").value(true))
                .andExpect(jsonPath("$.data.released").value(false));

        // A clinician cannot see unverified results.
        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/report").with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("REPORT_NOT_RELEASED"));

        // Phase 17: a supporting file can be attached (and removed) while the results await verification.
        UUID analyserPrintout = UUID.randomUUID();
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/attachments").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + analyserPrintout + "\"}"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(files).attach(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(analyserPrintout),
                org.mockito.ArgumentMatchers.eq("LAB_ATTACHMENT"), org.mockito.ArgumentMatchers.eq(UUID.fromString(orderId)), org.mockito.ArgumentMatchers.any());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/attachments").with(user(UUID.randomUUID(), "laboratory.read"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());

        // Four-eyes: the technician who entered results cannot verify them.
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/verify").with(user(TECHNICIAN, "laboratory.result.verify")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_VERIFICATION_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/verify").with(user(PATHOLOGIST, "laboratory.result.verify")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.released").value(true));
        // Released to the patient app (push + inbox) with a deep link and no clinical text; lab collectors were told
        // about the new order when it arrived.
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_LAB_REPORT_READY'
                  and payload->'metadata'->>'deepLink' = ? and payload->'metadata'->>'patientId' is not null
                  and payload->'recipients' = '[]'::jsonb""", Integer.class, "moms://lab-reports/" + orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_STAFF_WORKLIST_ITEM'
                  and payload->'metadata'->>'audienceAuthority' = 'laboratory.sample.collect'""", Integer.class)).isGreaterThanOrEqualTo(1);

        mvc.perform(get("/api/v1/laboratory/orders/" + orderId + "/report").with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.results.length()").value(2));
        // Phase 23: the summary source of the encounter carries the verified values; staff tokens cannot read it.
        String enc = jdbc.queryForObject("select encounter_id::text from lab_orders where id = ?::uuid", String.class, orderId);
        mvc.perform(get("/api/v1/laboratory/internal/summary-source?encounterIds=" + enc).with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$.data[0].results.length()").value(2)).andExpect(jsonPath("$.data[0].testName").value("Complete blood count"));
        mvc.perform(get("/api/v1/laboratory/internal/summary-source?encounterIds=" + enc).with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isForbidden());
        // Released: the attachments reach the patient; only a verifier adds more; nobody removes them.
        org.mockito.Mockito.verify(files).releaseToPatient(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("LAB_ATTACHMENT"),
                org.mockito.ArgumentMatchers.eq(UUID.fromString(orderId)), org.mockito.ArgumentMatchers.any());
        mvc.perform(post("/api/v1/laboratory/orders/" + orderId + "/attachments").with(user(TECHNICIAN, "laboratory.result.enter"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ATTACHMENT_AFTER_RELEASE"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/v1/laboratory/orders/" + orderId + "/attachments/" + analyserPrintout).with(user(PATHOLOGIST, "laboratory.result.verify")))
                .andExpect(status().isConflict());
        String completion = jdbc.queryForObject(
                "select payload->>'resultSummary' from outbox_events where destination_service='treatment-service' and payload->>'status'='COMPLETED' and payload->>'clinicalOrderId' = ?",
                String.class, clinicalOrder.toString());
        assertThat(completion).contains("CRITICAL VALUE");
        // IPD ward round: each laboratory step reaches the ordering doctor's list (sample collected, received, result
        // entered awaiting verification, verified), each with its own time.
        java.util.List<String> steps = jdbc.queryForList(
                "select payload->>'departmentStatus' from outbox_events where destination_service='treatment-service' and payload->>'clinicalOrderId' = ? order by created_at",
                String.class, clinicalOrder.toString());
        assertThat(steps).contains("SAMPLE_COLLECTED", "RECEIVED", "AWAITING_VERIFICATION", "VERIFIED");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where destination_service='treatment-service' and payload->>'clinicalOrderId' = ? and payload->>'at' is null",
                Integer.class, clinicalOrder.toString())).isZero();

        // Phase 10: collection and the verified result are in the patient's history, linked to the encounter.
        String patient = jdbc.queryForObject("select patient_id::text from lab_orders where id = ?::uuid", String.class, orderId);
        String encounter = jdbc.queryForObject("select encounter_id::text from lab_orders where id = ?::uuid", String.class, orderId);
        String history = mvc.perform(get("/api/v1/laboratory/internal/history/events?patientId=" + patient + "&hospitalId=" + HOSPITAL
                        + "&patientAudience=true").with(service()).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(history, "$.data.events[*].eventType");
        assertThat(types).containsExactly("LAB_RESULT_VERIFIED", "SAMPLE_COLLECTED");

        // Phase 18: the treating doctor finds the patient's investigations from the patient record (clinical access
        // only, newest first) and opens the released report; billing staff cannot.
        mvc.perform(get("/api/v1/laboratory/patients/{p}/reports", patient).with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(orderId))
                .andExpect(jsonPath("$.data.content[0].status").value("VERIFIED"));
        mvc.perform(get("/api/v1/laboratory/orders/{id}/report", orderId).with(user(UUID.randomUUID(), "treatment.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.released").value(true));
        mvc.perform(get("/api/v1/laboratory/patients/{p}/reports", patient).with(user(UUID.randomUUID(), "billing.read")))
                .andExpect(status().isForbidden());
        List<String> encounters = JsonPath.read(history, "$.data.events[*].encounterId");
        assertThat(encounters).allMatch(encounter::equals);
        // the verifying pathologist is the actor of the release event
        assertThat(String.valueOf(JsonPath.<Object>read(history, "$.data.events[0].actorRole"))).isEqualTo("VERIFYING");
        // Activity of the pathologist: the verification; of the ordering doctor: nothing here (ordering is treatment's event).
        String activity = mvc.perform(get("/api/v1/laboratory/internal/history/events?actorId=" + PATHOLOGIST + "&hospitalId=" + HOSPITAL)
                        .with(service()).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(activity, "$.data.events[*].eventType")).contains("LAB_RESULT_VERIFIED");
    }

    private String param(String testId, String code, String name, String unit, String lo, String hi, String critLo, String critHi, int order) throws Exception {
        var r = mvc.perform(post("/api/v1/laboratory/parameters").with(user(TECHNICIAN, "laboratory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"testDefinitionId":"%s","code":"%s","name":"%s","unit":"%s","resultType":"NUMERIC","referenceLow":%s,
                                 "referenceHigh":%s,"criticalLow":%s,"criticalHigh":%s,"sortOrder":%d}""".formatted(testId, code, name, unit, lo, hi, critLo, critHi, order)))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }
}

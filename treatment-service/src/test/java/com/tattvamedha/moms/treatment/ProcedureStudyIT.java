package com.tattvamedha.moms.treatment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import java.math.BigDecimal;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.AccessDecision;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.WardPatient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import com.tattvamedha.moms.common.api.ApiResponse;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 21: procedure fulfilment (ECG). A doctor orders a synthetic 12-lead ECG; a nurse performs it; a doctor
 * interprets it; a different doctor verifies and releases it. Synthetic findings only, not clinical guidance.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ProcedureStudyIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID CARDIOLOGIST = UUID.randomUUID();
    static final UUID NURSE = UUID.randomUUID();
    static final UUID DEPT = UUID.randomUUID();
    static final UUID ECG = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;
    /** Phase 25: admission-service care team (not running here). */
    @MockitoBean com.tattvamedha.moms.treatment.client.CareTeamClient careTeam;
    @MockitoBean NursingAccessClient access;
    @MockitoBean com.tattvamedha.moms.common.client.InternalServiceClient catalogue;

    @BeforeEach
    void stubs() {
        CareTeamStub.everyoneOnTheTeam(careTeam, jdbc);
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-002102", "MRN-TEST-002102", "TEST ECG Patient", "MALE", LocalDate.of(1970, 5, 5), "B_POS", null, "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                "Dr. Test Ordering", "DOCTOR", "ACTIVE", true, true, List.of(DEPT)));
        when(references.price(any(), eq(ECG), any(), any())).thenReturn(new PriceRef(ECG, "P20-PROC-ECG", "TEST – 12-lead ECG", "PROCEDURE",
                null, "GENERAL", LocalDate.now(), new BigDecimal("250.00"), BigDecimal.ZERO, "999316", true, "BASE"));
    }

    static JwtRequestPostProcessor user(UUID staffId, String name, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.nameUUIDFromBytes(staffId.toString().getBytes()).toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString())
                        .claim("departmentId", DEPT.toString()).claim("username", name).claim("displayName", name))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor doctor() {
        return user(DOCTOR, "Dr. Test Ordering", "treatment.read", "treatment.encounter.manage", "treatment.encounter.create",
                "treatment.order.create", "treatment.prescribe", "procedure.report", "procedure.verify");
    }

    static JwtRequestPostProcessor cardiologist() {
        return user(CARDIOLOGIST, "Dr. Test Cardiology", "treatment.read", "procedure.report", "procedure.verify");
    }

    static JwtRequestPostProcessor nurse() {
        return user(NURSE, "TEST Nurse ECG", "treatment.read", "procedure.perform");
    }

    static JwtRequestPostProcessor reception() {
        return user(UUID.randomUUID(), "TEST Reception", "healthcare.consumer.read");
    }

    String call(String method, String url, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        var b = method.equals("GET") ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
        return mvc.perform(b.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    /** Opens a synthetic inpatient encounter and orders an ECG. Returns {encounterId, orderId, patientId}. */
    String[] orderEcg() throws Exception {
        UUID patient = UUID.randomUUID();
        String enc = JsonPath.read(call("POST", "/api/v1/treatments/encounters", doctor(),
                "{\"patientId\":\"%s\",\"encounterType\":\"IPD\",\"departmentId\":\"%s\",\"admissionId\":\"%s\",\"chiefComplaint\":\"TEST\"}"
                        .formatted(patient, DEPT, UUID.randomUUID()), 201), "$.data.id");
        String order = JsonPath.read(call("POST", "/api/v1/treatments/encounters/" + enc + "/orders", doctor(),
                "{\"orderType\":\"PROCEDURE\",\"serviceId\":\"%s\",\"priority\":\"URGENT\",\"clinicalNotes\":\"TEST synthetic chest pain\"}".formatted(ECG), 201),
                "$.data.id");
        return new String[] {enc, order, patient.toString()};
    }

    String studyOf(String orderId) {
        return jdbc.queryForObject("select id::text from procedure_studies where clinical_order_id = ?::uuid", String.class, orderId);
    }

    /** A hospital with one cardiologist on duty may allow the interpreting doctor to verify; it is recorded as such. */
    @Test
    void hospitalMayAllowTheInterpretingClinicianToVerify() throws Exception {
        String settings = "/api/v1/treatments/settings/report-verification";
        JwtRequestPostProcessor admin = user(UUID.randomUUID(), "TEST Medical Superintendent", "hospital.report-verification.manage");
        String[] o = orderEcg();
        String study = studyOf(o[1]);
        call("POST", "/api/v1/treatments/procedures/" + study + "/perform", nurse(), "{\"notes\":\"TEST tracing\"}", 200);
        call("POST", "/api/v1/treatments/procedures/" + study + "/report", cardiologist(),
                "{\"findings\":\"TEST synthetic: sinus rhythm\",\"interpretation\":\"TEST synthetic: normal ECG\"}", 200);
        assertThat((Boolean) JsonPath.read(call("GET", settings, cardiologist(), null, 200), "$.data.secondPersonRequired")).isTrue();
        call("POST", "/api/v1/treatments/procedures/" + study + "/verify", cardiologist(), null, 403);
        mvc.perform(put(settings).with(cardiologist()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"secondPersonRequired\":false,\"reason\":\"One cardiologist on duty\"}")).andExpect(status().isForbidden());
        try {
            mvc.perform(put(settings).with(admin).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"secondPersonRequired\":false,\"reason\":\"One cardiologist on duty\"}")).andExpect(status().isOk());
            assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/procedures/" + study + "/verify", cardiologist(), null, 200),
                    "$.data.status")).isEqualTo("VERIFIED");
            assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PROCEDURE_VERIFIED%' "
                    + "and payload::text like '%interpreted and verified by the same person%'", Integer.class)).isEqualTo(1);
        } finally {
            mvc.perform(put(settings).with(admin).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"secondPersonRequired\":true,\"reason\":\"Back to two clinicians\"}")).andExpect(status().isOk());
        }
    }

    @Test
    void ecgIsPerformedInterpretedAndVerifiedByADifferentClinicianBeforeAnyoneSeesTheReport() throws Exception {
        String[] o = orderEcg();
        String study = studyOf(o[1]);
        // On the procedure worklist, urgent first; reception cannot see it.
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/treatments/procedures", nurse(), null, 200), "$.data.content[*].id")).contains(study);
        call("GET", "/api/v1/treatments/procedures", reception(), null, 403);

        // Interpretation before performing is refused; a nurse cannot interpret; performing is recorded once.
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/procedures/" + study + "/report", cardiologist(),
                "{\"findings\":\"TEST\",\"interpretation\":\"TEST\"}", 409), "$.code")).isEqualTo("PROCEDURE_NOT_PERFORMED");
        call("POST", "/api/v1/treatments/procedures/" + study + "/report", nurse(), "{\"findings\":\"x\",\"interpretation\":\"y\"}", 403);
        String performed = call("POST", "/api/v1/treatments/procedures/" + study + "/perform", nurse(), "{\"notes\":\"TEST tracing acquired\"}", 200);
        assertThat((String) JsonPath.read(performed, "$.data.performedByName")).isEqualTo("TEST Nurse ECG");
        call("POST", "/api/v1/treatments/procedures/" + study + "/perform", nurse(), "{}", 409);
        // Once performed, the doctor can no longer cancel the order, and the old "complete" shortcut is refused.
        call("POST", "/api/v1/treatments/encounters/" + o[0] + "/orders/" + o[1] + "/cancel", doctor(), "{\"reason\":\"TEST\"}", 409);
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/encounters/" + o[0] + "/orders/" + o[1] + "/complete", doctor(),
                "{\"reason\":\"TEST\"}", 422), "$.code")).isEqualTo("USE_PROCEDURE_WORKLIST");

        call("POST", "/api/v1/treatments/procedures/" + study + "/report", cardiologist(),
                "{\"findings\":\"TEST synthetic: sinus rhythm, rate 72\",\"interpretation\":\"TEST synthetic: normal ECG\"}", 200);
        // Before verification the nurse sees no findings; the author cannot verify their own report.
        String draft = call("GET", "/api/v1/treatments/procedures/" + study, nurse(), null, 200);
        assertThat((Object) com.jayway.jsonpath.JsonPath.using(com.jayway.jsonpath.Configuration.defaultConfiguration().addOptions(com.jayway.jsonpath.Option.DEFAULT_PATH_LEAF_TO_NULL)).parse(draft).read("$.data.findings")).isNull();
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/procedures/" + study + "/verify", cardiologist(), null, 403), "$.code"))
                .isEqualTo("SELF_VERIFICATION_NOT_ALLOWED");
        // Another clinician cannot overwrite the author's report.
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/procedures/" + study + "/report", doctor(),
                "{\"findings\":\"x\",\"interpretation\":\"y\"}", 422), "$.code")).isEqualTo("REPORT_WRITTEN_BY_OTHER");

        String verified = call("POST", "/api/v1/treatments/procedures/" + study + "/verify", doctor(), null, 200);
        assertThat((String) JsonPath.read(verified, "$.data.verifiedByName")).isEqualTo("Dr. Test Ordering");
        assertThat((String) JsonPath.read(verified, "$.data.reportedByName")).isEqualTo("Dr. Test Cardiology");
        call("POST", "/api/v1/treatments/procedures/" + study + "/verify", doctor(), null, 409);

        // The order is completed with the interpretation; everyone with treatment.read now sees the report.
        assertThat(jdbc.queryForObject("select status || '|' || result_summary from clinical_orders where id = ?::uuid", String.class, o[1]))
                .isEqualTo("COMPLETED|TEST synthetic: normal ECG");
        assertThat((String) JsonPath.read(call("GET", "/api/v1/treatments/procedures/" + study, nurse(), null, 200), "$.data.findings"))
                .contains("sinus rhythm");
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/treatments/patients/" + o[2] + "/procedures", doctor(), null, 200), "$.data[*].status"))
                .containsExactly("VERIFIED");
        // Released: the ordering doctor and the patient were notified.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ?", Integer.class,
                "%procedure-released:" + study + "%")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ?", Integer.class,
                "%procedure-report:" + study + "%")).isEqualTo(1);
        // The two-person rule is the hospital's choice (report_verification_settings), checked when verifying.
    }

    @Test
    void anEcgCancelledBeforeItIsPerformedLeavesTheWorklist() throws Exception {
        String[] o = orderEcg();
        String study = studyOf(o[1]);
        call("POST", "/api/v1/treatments/encounters/" + o[0] + "/orders/" + o[1] + "/cancel", doctor(), "{\"reason\":\"TEST ordered in error\"}", 200);
        assertThat(jdbc.queryForObject("select status from procedure_studies where id = ?::uuid", String.class, study)).isEqualTo("CANCELLED");
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/treatments/procedures", nurse(), null, 200), "$.data.content[*].id"))
                .doesNotContain(study);
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/procedures/" + study + "/perform", nurse(), "{}", 409), "$.message"))
                .contains("cancelled");
    }

    static final UUID CBC = UUID.randomUUID();
    static final UUID CONSULT = UUID.randomUUID();

    @Test
    void aDiagnosticPackageBecomesOneOrderPerComponentChargedOnceAtThePackagePrice() throws Exception {
        UUID pkg = UUID.randomUUID();
        when(references.price(any(), eq(CBC), any(), any())).thenReturn(new PriceRef(CBC, "P20-LAB-CBC", "TEST – CBC", "LAB_TEST",
                null, "GENERAL", LocalDate.now(), new BigDecimal("300.00"), BigDecimal.ZERO, "999316", true, "BASE"));
        when(references.price(any(), eq(CONSULT), any(), any())).thenReturn(new PriceRef(CONSULT, "C-1", "TEST consultation", "CONSULTATION",
                null, "GENERAL", LocalDate.now(), new BigDecimal("500.00"), BigDecimal.ZERO, "999312", true, "BASE"));
        when(catalogue.getOptional(eq("healthcare-service-catalog-service"), org.mockito.ArgumentMatchers.startsWith("/api/v1/healthcare-services/packages/"),
                any(), any(), any())).thenReturn(Optional.of(ApiResponse.ok(Map.of("id", pkg.toString(), "code", "TEST-PKG", "name",
                "TEST Cardiac checkup", "status", "ACTIVE", "packagePrice", "900.00", "taxPercent", "0"))));
        when(catalogue.getOptional(eq("healthcare-service-catalog-service"), org.mockito.ArgumentMatchers.startsWith("/api/v1/healthcare-services/package-items"),
                any(), any(), any())).thenReturn(Optional.of(ApiResponse.ok(Map.of("content", List.of(
                Map.of("serviceId", CBC.toString()), Map.of("serviceId", ECG.toString()), Map.of("serviceId", CONSULT.toString()))))));
        UUID patient = UUID.randomUUID();
        String enc = JsonPath.read(call("POST", "/api/v1/treatments/encounters", doctor(),
                "{\"patientId\":\"%s\",\"encounterType\":\"IPD\",\"departmentId\":\"%s\",\"admissionId\":\"%s\",\"chiefComplaint\":\"TEST\"}"
                        .formatted(patient, DEPT, UUID.randomUUID()), 201), "$.data.id");
        String result = call("POST", "/api/v1/treatments/encounters/" + enc + "/packages", doctor(),
                "{\"packageId\":\"%s\",\"priority\":\"ROUTINE\"}".formatted(pkg), 201);
        assertThat(JsonPath.<List<String>>read(result, "$.data.orders[*].orderType")).containsExactly("LAB", "PROCEDURE");
        assertThat(JsonPath.<List<String>>read(result, "$.data.notOrderable")).containsExactly("TEST consultation");
        String group = JsonPath.read(result, "$.data.packageOrderId");
        // Each component is its own order: the lab test goes to the laboratory, the ECG to the procedure worklist.
        assertThat(jdbc.queryForObject("select count(*) from clinical_orders where package_order_id = ?::uuid", Integer.class, group)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from procedure_studies s join clinical_orders o on o.id = s.clinical_order_id"
                + " where o.package_order_id = ?::uuid", Integer.class, group)).isEqualTo(1);
        // Charged once at the package price; the components are not charged separately.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ?", Integer.class,
                "%CLINICAL_PACKAGE:" + group + "%")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events e join clinical_orders o on e.idempotency_key like '%CLINICAL_ORDER:' || o.id || '%'"
                + " where o.package_order_id = ?::uuid", Integer.class, group)).isZero();
        // A package with nothing orderable is refused with a clear reason.
        when(catalogue.getOptional(eq("healthcare-service-catalog-service"), org.mockito.ArgumentMatchers.startsWith("/api/v1/healthcare-services/package-items"),
                any(), any(), any())).thenReturn(Optional.of(ApiResponse.ok(Map.of("content", List.of(Map.of("serviceId", CONSULT.toString()))))));
        assertThat((String) JsonPath.read(call("POST", "/api/v1/treatments/encounters/" + enc + "/packages", doctor(),
                "{\"packageId\":\"%s\",\"priority\":\"ROUTINE\"}".formatted(pkg), 422), "$.code")).isEqualTo("PACKAGE_HAS_NO_DIAGNOSTICS");
    }
}

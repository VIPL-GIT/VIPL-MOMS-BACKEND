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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.treatment.client.CareTeamClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * IPD ward-round ordering: every treating doctor on the care team (attending, covering, consultant) opens or reuses
 * their own inpatient encounter from the ward round and orders under their own name; departments receive the real
 * ordering doctor and the admission; the admission-wide list shows every doctor's orders with the department's own
 * step. The care team (admission-service) is simulated in memory. Synthetic data only.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class WardRoundOrderingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID GENERAL = UUID.randomUUID();
    static final UUID CARDIOLOGY = UUID.randomUUID();
    static final UUID ATTENDING = UUID.randomUUID();
    static final UUID COVERING = UUID.randomUUID();
    static final UUID CARDIO = UUID.randomUUID();
    static final UUID STRANGER = UUID.randomUUID();
    static final UUID CBC = UUID.randomUUID();
    static final UUID CHEST_XRAY = UUID.randomUUID();
    static final UUID ECG = UUID.randomUUID();
    static final UUID MEDICINE = UUID.randomUUID();
    static final Map<UUID, List<UUID>> DEPARTMENTS = Map.of(ATTENDING, List.of(GENERAL), COVERING, List.of(GENERAL),
            CARDIO, List.of(CARDIOLOGY), STRANGER, List.of(GENERAL));
    static final Map<UUID, String> NAMES = Map.of(ATTENDING, "Dr. TEST Round Attending", COVERING, "Dr. TEST Round Covering",
            CARDIO, "Dr. TEST Round Cardio", STRANGER, "Dr. TEST Round Stranger");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;
    @MockitoBean NursingAccessClient nursingAccess;
    @MockitoBean CareTeamClient careTeam;

    /** admission -> member -> roles (simulated admission-service care team). */
    final Map<UUID, Map<UUID, List<String>>> team = new ConcurrentHashMap<>();
    final Map<UUID, UUID> patientOf = new ConcurrentHashMap<>();
    final Map<UUID, String> admissionStatus = new ConcurrentHashMap<>();

    @BeforeEach
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-003101", "MRN-TEST-003101", "TEST Patient Round", "FEMALE", LocalDate.of(1966, 6, 6), "O_POS", "9000000031", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            return new ClinicianRef(id, TENANT, NAMES.getOrDefault(id, "Dr. TEST"), "DOCTOR", "ACTIVE", true, true,
                    DEPARTMENTS.getOrDefault(id, List.of(GENERAL)));
        });
        when(references.activeDepartment(any(), any())).thenAnswer(inv -> {
            UUID d = inv.getArgument(1);
            return new DepartmentRef(d, TENANT, HOSPITAL, "D", d.equals(CARDIOLOGY) ? "TEST Cardiology" : "TEST General Medicine", "ACTIVE");
        });
        price(CBC, "LAB-CBC", "TEST Complete blood count", "LAB_TEST", "350.00");
        price(CHEST_XRAY, "RAD-CXR", "TEST Chest X-ray PA", "IMAGING", "450.00");
        price(ECG, "PROC-ECG", "TEST 12-lead ECG", "PROCEDURE", "300.00");
        when(safety.medicine(any(), eq(MEDICINE))).thenReturn(new MedicineRef(MEDICINE, "MED-TEST-31", "Testoparin 40", "Testoparin",
                "40 mg", "INJECTION", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(false, List.of()));
        when(careTeam.access(any(), any(), any())).thenAnswer(inv -> {
            UUID admission = inv.getArgument(1);
            UUID staff = inv.getArgument(2);
            List<String> roles = staff == null ? null : team.getOrDefault(admission, Map.of()).get(staff);
            String st = admissionStatus.getOrDefault(admission, "ADMITTED");
            return new CareTeamClient.Access(admission, patientOf.get(admission), "IPD-TEST-31", st, "ADMITTED".equals(st), ATTENDING,
                    NAMES.get(ATTENDING), GENERAL, UUID.randomUUID(), "TEST Medical Ward", "MW-31", roles != null,
                    roles == null ? List.of() : roles);
        });
    }

    void price(UUID id, String code, String name, String type, String amount) {
        when(references.price(any(), eq(id), any(), any())).thenReturn(new PriceRef(id, code, name, type, null, "GENERAL", LocalDate.now(),
                new BigDecimal(amount), BigDecimal.ZERO, "999311", true, "CATALOGUE"));
    }

    static JwtRequestPostProcessor doctor(UUID staff, String... extra) {
        List<String> base = new ArrayList<>(List.of("treatment.read", "treatment.encounter.manage", "treatment.encounter.create",
                "treatment.diagnosis.enter", "treatment.prescribe", "treatment.order.create", "treatment.result.acknowledge"));
        base.addAll(Arrays.asList(extra));
        UUID dept = DEPARTMENTS.getOrDefault(staff, List.of(GENERAL)).get(0);
        return jwt().jwt(j -> j.subject(UUID.nameUUIDFromBytes(staff.toString().getBytes()).toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staff.toString()).claim("departmentId", dept.toString())
                        .claim("username", NAMES.getOrDefault(staff, "x")).claim("displayName", NAMES.getOrDefault(staff, "Dr. TEST")))
                .authorities(base.stream().map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "laboratory-service"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
    }

    String call(String method, String url, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        var b = switch (method) {
            case "GET" -> get(url);
            case "PUT" -> put(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
            default -> post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
        };
        b.header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()).header("Idempotency-Key", UUID.randomUUID().toString());
        return mvc.perform(b.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    String myEncounter(UUID doctor, UUID admission) throws Exception {
        String r = call("POST", "/api/v1/treatments/admissions/" + admission + "/my-encounter", doctor(doctor), null, 200);
        assertThat(JsonPath.<Boolean>read(r, "$.data.mayOrder")).isTrue();
        return JsonPath.read(r, "$.data.encounterId");
    }

    String order(UUID doctor, String encounter, String type, UUID service, UUID round) throws Exception {
        String r = call("POST", "/api/v1/treatments/encounters/" + encounter + "/orders", doctor(doctor),
                "{\"orderType\":\"%s\",\"serviceId\":\"%s\",\"priority\":\"URGENT\",\"roundSessionId\":\"%s\"}".formatted(type, service, round), 201);
        return JsonPath.read(r, "$.data.id");
    }

    String outboxPayload(String orderId) {
        return jdbc.queryForObject("select payload::text from outbox_events where idempotency_key = ?", String.class, "order:" + orderId);
    }

    UUID admission(Map<UUID, List<String>> members) {
        UUID admission = UUID.randomUUID();
        patientOf.put(admission, UUID.randomUUID());
        team.put(admission, new ConcurrentHashMap<>(members));
        return admission;
    }

    @Test
    void everyTreatingDoctorOrdersFromTheWardRoundUnderTheirOwnName() throws Exception {
        UUID admission = admission(Map.of(ATTENDING, List.of("ATTENDING"), COVERING, List.of("COVERING"), CARDIO, List.of("CONSULTANT")));
        String base = "/api/v1/treatments/admissions/" + admission;

        // Before ordering: no encounter yet, but the attending may order.
        String before = call("GET", base + "/my-encounter", doctor(ATTENDING), null, 200);
        assertThat((Object) com.jayway.jsonpath.JsonPath.using(com.jayway.jsonpath.Configuration.defaultConfiguration().addOptions(com.jayway.jsonpath.Option.DEFAULT_PATH_LEAF_TO_NULL)).parse(before).read("$.data.encounterId")).isNull();
        assertThat(JsonPath.<Boolean>read(before, "$.data.mayOrder")).isTrue();

        // The attending's own inpatient encounter is opened once and then reused (no duplicate encounters).
        String first = call("POST", base + "/my-encounter", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<Boolean>read(first, "$.data.created")).isTrue();
        String attendingEnc = JsonPath.read(first, "$.data.encounterId");
        String again = call("POST", base + "/my-encounter", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<String>read(again, "$.data.encounterId")).isEqualTo(attendingEnc);
        assertThat(JsonPath.<Boolean>read(again, "$.data.created")).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from encounters where admission_id = ? and doctor_id = ?", Integer.class, admission, ATTENDING))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select encounter_type from encounters where id = ?::uuid", String.class, attendingEnc)).isEqualTo("IPD");

        // Covering doctor and cardiologist each get their own encounter on the same admission.
        String coveringEnc = myEncounter(COVERING, admission);
        String cardioEnc = myEncounter(CARDIO, admission);
        assertThat(List.of(attendingEnc, coveringEnc, cardioEnc)).doesNotHaveDuplicates();

        // Orders from one ward round, by three different doctors.
        UUID round = UUID.randomUUID();
        String cbc = order(ATTENDING, attendingEnc, "LAB", CBC, round);
        String xray = order(COVERING, coveringEnc, "RADIOLOGY", CHEST_XRAY, round);
        String ecg = order(CARDIO, cardioEnc, "PROCEDURE", ECG, UUID.randomUUID());

        // Departments receive the doctor who actually ordered, and the admission.
        String labPayload = outboxPayload(cbc);
        assertThat(labPayload).contains(ATTENDING.toString()).contains("Dr. TEST Round Attending").contains(admission.toString());
        String radPayload = outboxPayload(xray);
        assertThat(radPayload).contains(COVERING.toString()).contains("Dr. TEST Round Covering").contains(admission.toString());
        // One billing charge per order, against the admission (no duplicate charges).
        for (String o : List.of(cbc, xray, ecg)) {
            assertThat(jdbc.queryForObject("select count(*) from outbox_events where event_type = 'CHARGE_POSTED' and aggregate_id = ?::uuid",
                    Integer.class, o)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select payload::text from outbox_events where event_type = 'CHARGE_POSTED' and aggregate_id = ?::uuid",
                    String.class, o)).contains(admission.toString());
            assertThat(jdbc.queryForObject("select round_session_id is not null from clinical_orders where id = ?::uuid", Boolean.class, o)).isTrue();
        }

        // The admission-wide list shows every doctor's orders.
        String all = call("GET", base + "/investigations", doctor(COVERING), null, 200);
        assertThat(JsonPath.<List<String>>read(all, "$.data[*].orderId")).contains(cbc, xray, ecg);
        assertThat(JsonPath.<List<String>>read(all, "$.data[*].orderedByName"))
                .contains("Dr. TEST Round Attending", "Dr. TEST Round Covering", "Dr. TEST Round Cardio");
        assertThat(JsonPath.<List<String>>read(all, "$.data[?(@.orderId == '" + ecg + "')].orderedByDepartment")).containsExactly("TEST Cardiology");

        // Filters: this round, ordering doctor, type.
        String thisRound = call("GET", base + "/investigations?roundSessionId=" + round, doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(thisRound, "$.data[*].orderId")).containsExactlyInAnyOrder(cbc, xray);
        String byCardio = call("GET", base + "/investigations?orderedBy=" + CARDIO, doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(byCardio, "$.data[*].orderId")).containsExactly(ecg);
        String labs = call("GET", base + "/investigations?type=LAB", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(labs, "$.data[*].orderId")).containsExactly(cbc);
        String today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        String dated = call("GET", base + "/investigations?from=" + today + "&to=" + today, doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(dated, "$.data[*].orderId")).contains(cbc, xray, ecg);
        call("GET", base + "/investigations?status=NONSENSE", doctor(ATTENDING), null, 422);

        // Department steps come back; an older event never overwrites a newer one.
        Instant t1 = Instant.now().minusSeconds(120);
        Instant t2 = Instant.now().minusSeconds(60);
        departmentStep(cbc, "IN_PROGRESS", "RECEIVED", t2);
        departmentStep(cbc, "IN_PROGRESS", "SAMPLE_COLLECTED", t1);
        String inProgress = call("GET", base + "/investigations?status=IN_PROGRESS", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(inProgress, "$.data[?(@.orderId == '" + cbc + "')].departmentStatus")).containsExactly("RECEIVED");
        assertThat(JsonPath.<List<String>>read(inProgress, "$.data[*].orderId")).doesNotContain(xray);
        departmentStep(xray, "IN_PROGRESS", "AWAITING_VERIFICATION", Instant.now());

        // The result is released: the order is done and visible to every member, with the summary.
        call("POST", "/api/v1/treatments/internal/order-status", service(),
                "{\"clinicalOrderId\":\"%s\",\"status\":\"COMPLETED\",\"resultSummary\":\"TEST Hb 12.1 g/dL\",\"departmentStatus\":\"VERIFIED\",\"at\":\"%s\"}"
                        .formatted(cbc, Instant.now()), 200);
        String done = call("GET", base + "/investigations?status=DONE", doctor(CARDIO), null, 200);
        assertThat(JsonPath.<List<String>>read(done, "$.data[*].orderId")).containsExactly(cbc);
        assertThat(JsonPath.<String>read(done, "$.data[0].resultSummary")).contains("Hb 12.1");
        assertThat(JsonPath.<String>read(done, "$.data[0].departmentStatus")).isEqualTo("VERIFIED");
        String pending = call("GET", base + "/investigations?status=OPEN", doctor(CARDIO), null, 200);
        assertThat(JsonPath.<List<String>>read(pending, "$.data[*].orderId")).contains(xray, ecg).doesNotContain(cbc);
    }

    void departmentStep(String order, String status, String departmentStatus, Instant at) throws Exception {
        call("POST", "/api/v1/treatments/internal/order-status", service(),
                "{\"clinicalOrderId\":\"%s\",\"status\":\"%s\",\"departmentStatus\":\"%s\",\"at\":\"%s\"}".formatted(order, status, departmentStatus, at), 200);
    }

    @Test
    void wardRoundPrescriptionCarriesTheRound() throws Exception {
        UUID admission = admission(Map.of(ATTENDING, List.of("ATTENDING")));
        String enc = myEncounter(ATTENDING, admission);
        UUID round = UUID.randomUUID();
        String r = call("POST", "/api/v1/treatments/encounters/" + enc + "/prescriptions", doctor(ATTENDING), """
                {"items":[{"medicineId":"%s","dose":"40 mg","route":"SC","frequency":"OD","durationDays":5,"quantity":5}],"roundSessionId":"%s"}"""
                .formatted(MEDICINE, round), 201);
        String id = JsonPath.read(r, "$.data.prescription.id");
        assertThat(jdbc.queryForObject("select round_session_id from prescriptions where id = ?::uuid", UUID.class, id)).isEqualTo(round);
    }

    @Test
    void onlyTheCareTeamOfAnOpenAdmissionMayOrder() throws Exception {
        UUID admission = admission(Map.of(ATTENDING, List.of("ATTENDING"), CARDIO, List.of("CONSULTANT")));
        String base = "/api/v1/treatments/admissions/" + admission + "/my-encounter";

        // A doctor of the hospital who is not on the care team: told why, and refused.
        String view = call("GET", base, doctor(STRANGER), null, 200);
        assertThat(JsonPath.<Boolean>read(view, "$.data.mayOrder")).isFalse();
        assertThat(JsonPath.<String>read(view, "$.data.reason")).contains("care team");
        call("POST", base, doctor(STRANGER), null, 403);
        assertThat(jdbc.queryForObject("select count(*) from encounters where admission_id = ? and doctor_id = ?", Integer.class, admission, STRANGER))
                .isZero();

        // Hospital policy "consultants recommend": a consultant-only member cannot open an ordering encounter.
        JwtRequestPostProcessor superintendent = doctor(UUID.randomUUID(), "treatment.encounter.override", "admission.careteam.manage");
        call("PUT", "/api/v1/treatments/consultation-policy", superintendent,
                "{\"consultantOrderMode\":\"RECOMMEND\",\"followUpAccessHours\":48,\"duplicateWindowHours\":24}", 200);
        try {
            assertThat(JsonPath.<Boolean>read(call("GET", base, doctor(CARDIO), null, 200), "$.data.mayOrder")).isFalse();
            call("POST", base, doctor(CARDIO), null, 403);
            myEncounter(ATTENDING, admission);
        } finally {
            call("PUT", "/api/v1/treatments/consultation-policy", superintendent,
                    "{\"consultantOrderMode\":\"DIRECT\",\"followUpAccessHours\":48,\"duplicateWindowHours\":24}", 200);
        }

        // A discharged admission: no new ordering encounter.
        UUID closed = admission(Map.of(ATTENDING, List.of("ATTENDING")));
        admissionStatus.put(closed, "DISCHARGED");
        String closedView = call("GET", "/api/v1/treatments/admissions/" + closed + "/my-encounter", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<Boolean>read(closedView, "$.data.mayOrder")).isFalse();
        call("POST", "/api/v1/treatments/admissions/" + closed + "/my-encounter", doctor(ATTENDING), null, 403);
    }
}

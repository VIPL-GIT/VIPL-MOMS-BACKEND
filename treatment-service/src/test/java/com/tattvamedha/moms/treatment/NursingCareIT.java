package com.tattvamedha.moms.treatment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.AccessDecision;
import com.tattvamedha.moms.treatment.client.NursingAccessClient.WardPatient;
import com.tattvamedha.moms.treatment.service.impl.NursingCareService;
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
 * Phase 21: doctor orders drive the ward nursing queue. Synthetic patients, wards, nurses and a synthetic medicine
 * ("Testamol"); the times and doses are test values only, not clinical guidance.
 *
 * <p>Ward coverage is owned by admission-service; here {@link NursingAccessClient} is stubbed so each test decides
 * who covers which ward. The coverage rules themselves are tested in admission-service (WardNursingIT).</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class NursingCareIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID NURSE_A = UUID.randomUUID();
    static final UUID NURSE_B = UUID.randomUUID();
    static final UUID MEDICINE = UUID.randomUUID();
    static final UUID SALINE = UUID.randomUUID();
    static final UUID DEPT = UUID.randomUUID();
    static final UUID GENERAL_WARD = UUID.randomUUID();
    static final UUID SURGICAL_WARD = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired NursingCareService care;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;
    /** Phase 25: admission-service care team (not running here). */
    @MockitoBean com.tattvamedha.moms.treatment.client.CareTeamClient careTeam;
    @MockitoBean NursingAccessClient access;

    /** admission → current ward; staff → covered wards. The stub answers like admission-service would. */
    final Map<UUID, UUID> wardOf = new ConcurrentHashMap<>();
    final Map<UUID, UUID> patientOf = new ConcurrentHashMap<>();
    final Map<UUID, UUID> encounterOf = new ConcurrentHashMap<>();
    final Map<UUID, List<UUID>> covers = new ConcurrentHashMap<>();
    final Map<UUID, Boolean> active = new ConcurrentHashMap<>();

    @BeforeEach
    void stubs() {
        CareTeamStub.everyoneOnTheTeam(careTeam, jdbc);
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-002101", "MRN-TEST-002101", "TEST Inpatient", "FEMALE", LocalDate.of(1980, 1, 1), "O_POS", null, "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                "Dr. Test Ward", "DOCTOR", "ACTIVE", true, true, List.of(DEPT)));
        when(safety.medicine(any(), eq(MEDICINE))).thenReturn(new MedicineRef(MEDICINE, "MED-TEST-21", "Testamol 500", "Testamol",
                "500 mg", "TABLET", "ACTIVE", false, false));
        when(safety.medicine(any(), eq(SALINE))).thenReturn(new MedicineRef(SALINE, "MED-TEST-22", "TEST Saline", "Sodium chloride",
                "0.9%", "INFUSION", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(true, List.of()));
        when(access.access(any(), any())).thenAnswer(inv -> {
            var scope = (com.tattvamedha.moms.common.security.Scope) inv.getArgument(0);
            UUID admission = inv.getArgument(1);
            UUID ward = wardOf.get(admission);
            boolean covered = covers.getOrDefault(scope.actor().staffId(), List.of()).contains(ward);
            return new AccessDecision(admission, patientOf.get(admission), encounterOf.get(admission), ward,
                    ward == GENERAL_WARD ? "TEST General Ward" : "TEST Surgical Ward", "B-1", "ADMITTED",
                    active.getOrDefault(admission, true), covered);
        });
        when(access.coveredPatients(any(), any())).thenAnswer(inv -> {
            var scope = (com.tattvamedha.moms.common.security.Scope) inv.getArgument(0);
            List<UUID> wards = covers.getOrDefault(scope.actor().staffId(), List.of());
            List<WardPatient> out = new ArrayList<>();
            wardOf.forEach((adm, ward) -> {
                if (wards.contains(ward) && active.getOrDefault(adm, true)) {
                    out.add(new WardPatient(adm, "IPD-TEST", patientOf.get(adm), "TEST Inpatient", "UHID-TEST-002101", encounterOf.get(adm),
                            ward, ward == GENERAL_WARD ? "TEST General Ward" : "TEST Surgical Ward", "R-1", "B-1", "ADMITTED",
                            "Dr. Test Ward", Instant.now(), true));
                }
            });
            return out;
        });
    }

    @AfterEach
    void realTime() {
        care.useClock(Clock.systemUTC());
    }

    static JwtRequestPostProcessor user(UUID staffId, String name, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString())
                        .claim("departmentId", DEPT.toString()).claim("username", name).claim("displayName", name))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor doctor() {
        return user(DOCTOR, "Dr. Test Ward", "treatment.read", "treatment.encounter.manage", "treatment.encounter.create",
                "treatment.prescribe", "treatment.vitals.record");
    }

    static JwtRequestPostProcessor nurse(UUID id, String name) {
        return user(id, name, "treatment.read", "treatment.vitals.record", "treatment.medication.administer", "admission.nursing.manage");
    }

    /** Admits a synthetic patient to a ward and opens the inpatient encounter. Returns the admission id. */
    UUID admit(UUID ward) throws Exception {
        UUID patient = UUID.randomUUID();
        UUID admission = UUID.randomUUID();
        var r = mvc.perform(post("/api/v1/treatments/encounters").with(doctor()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"IPD\",\"departmentId\":\"%s\",\"admissionId\":\"%s\",\"chiefComplaint\":\"TEST\"}"
                                .formatted(patient, DEPT, admission)))
                .andExpect(status().isCreated()).andReturn();
        encounterOf.put(admission, UUID.fromString(JsonPath.read(r.getResponse().getContentAsString(), "$.data.id")));
        patientOf.put(admission, patient);
        wardOf.put(admission, ward);
        return admission;
    }

    String prescribe(UUID admission, String itemsJson) throws Exception {
        var r = mvc.perform(post("/api/v1/treatments/encounters/" + encounterOf.get(admission) + "/prescriptions").with(doctor())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[" + itemsJson + "]}"))
                .andExpect(status().isCreated()).andReturn();
        return r.getResponse().getContentAsString();
    }

    static String hhmm(Instant at) {
        return at.atZone(IST).toLocalTime().truncatedTo(ChronoUnit.MINUTES).format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    String record(String taskId, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        return mvc.perform(post("/api/v1/treatments/nursing/dose-tasks/" + taskId + "/record").with(who)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    static final String SCAN = "\"identification\":{\"method\":\"SCAN\"}";

    @Test
    void signedOrderBecomesWardTasksOnlyForTheCoveringNurseAndEachDoseIsChartedOnce() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));
        covers.put(NURSE_B, List.of(GENERAL_WARD));
        Instant due = Instant.now().plus(10, ChronoUnit.MINUTES);
        String times = hhmm(due) + "," + hhmm(due.plus(12, ChronoUnit.HOURS));
        String rx = prescribe(adm, ("{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST twice daily\","
                + "\"durationDays\":2,\"quantity\":4,\"administrationTimes\":\"%s\"}").formatted(MEDICINE, times));
        assertThat((String) JsonPath.read(rx, "$.data.items[0].administrationTimes")).isNotBlank();

        // Times must be clock times; as-needed needs its instructions; schedules are for inpatients.
        mvc.perform(post("/api/v1/treatments/encounters/" + encounterOf.get(adm) + "/prescriptions").with(doctor()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"x\",\"quantity\":1,\"administrationTimes\":\"8am\"}]}".formatted(MEDICINE)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("ADMINISTRATION_TIME_INVALID"));
        mvc.perform(post("/api/v1/treatments/encounters/" + encounterOf.get(adm) + "/prescriptions").with(doctor()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"PRN\",\"quantity\":1,\"prn\":true}]}".formatted(MEDICINE)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("PRN_INSTRUCTIONS_REQUIRED"));

        // Nurse A covers the General Ward: the dose due in 10 minutes is in her queue, due now.
        String list = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.onDuty").value(true))
                .andReturn().getResponse().getContentAsString();
        List<String> dueNow = JsonPath.read(list, "$.data.patients[0].doses[?(@.bucket == 'DUE_NOW')].id");
        assertThat(dueNow).hasSize(1);
        String task = dueNow.get(0);
        // A nurse of another ward sees nothing and cannot record it.
        covers.put(NURSE_B, List.of(SURGICAL_WARD));
        mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_B, "TEST Nurse B")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.onDuty").value(false))
                .andExpect(jsonPath("$.data.patients.length()").value(0));
        record(task, nurse(NURSE_B, "TEST Nurse B"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 403);
        covers.put(NURSE_B, List.of(GENERAL_WARD));

        // Identification is required; a different dose from the order is refused.
        record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"}", 400);
        assertThat((String) JsonPath.read(record(task, nurse(NURSE_A, "TEST Nurse A"),
                "{\"outcome\":\"GIVEN\",\"doseGiven\":\"2 tablets\"," + SCAN + "}", 422), "$.code")).isEqualTo("DOSE_DIFFERS_FROM_ORDER");

        // Nurse B is handling it: Nurse A is told so and cannot record over her.
        mvc.perform(post("/api/v1/treatments/nursing/dose-tasks/" + task + "/claim").with(nurse(NURSE_B, "TEST Nurse B")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.claimedByName").value("TEST Nurse B"));
        assertThat((String) JsonPath.read(record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 409), "$.code"))
                .isEqualTo("DOSE_BEING_HANDLED");
        mvc.perform(post("/api/v1/treatments/nursing/dose-tasks/" + task + "/release").with(nurse(NURSE_B, "TEST Nurse B"))).andExpect(status().isOk());

        // Both nurses press "Given" at the same moment: exactly one chart entry.
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (UUID n : List.of(NURSE_A, NURSE_B)) {
            results.add(pool.submit(() -> {
                go.await();
                return mvc.perform(post("/api/v1/treatments/nursing/dose-tasks/" + task + "/record").with(nurse(n, "TEST Nurse " + n))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\"," + SCAN + "}")).andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : results) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertThat(codes).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from medication_administrations where dose_task_id = ?", Integer.class, UUID.fromString(task)))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from medication_dose_tasks where id = ?", String.class, UUID.fromString(task))).isEqualTo("GIVEN");
        // The other nurse now sees it completed with the name of the nurse who gave it.
        String after = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_B, "TEST Nurse B")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> doneBy = JsonPath.read(after, "$.data.patients[0].doses[?(@.id == '" + task + "')].completedByName");
        assertThat(doneBy.get(0)).startsWith("TEST Nurse ");

        // The doctor's view shows the same: who gave it and when.
        mvc.perform(get("/api/v1/treatments/nursing/admissions/" + adm + "/care").with(doctor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.doses[0].status").value("GIVEN"));

        // Ad-hoc charting of a scheduled medicine is refused (it would bypass the one-entry-per-dose rule).
        String item = JsonPath.read(rx, "$.data.items[0].id");
        mvc.perform(post("/api/v1/treatments/prescription-items/" + item + "/administrations").with(nurse(NURSE_A, "TEST Nurse A"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\"}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("USE_SCHEDULED_DOSE"));
    }

    /** Phase 23: the doctor sees order, pharmacy and nursing status apart; "given" only when a nurse recorded it. */
    @Test
    void medicationStatusKeepsOrderPharmacyAndNursingApart() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));
        Instant due = Instant.now().plus(10, ChronoUnit.MINUTES);
        String line = "{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST once daily\","
                + "\"durationDays\":3,\"quantity\":3,\"administrationTimes\":\"%s\"}";
        // Three separate prescriptions (one medicine may appear only once per prescription).
        String rx = prescribe(adm, line.formatted(MEDICINE, hhmm(due)));
        String rx2 = prescribe(adm, line.formatted(MEDICINE, hhmm(due)));
        String rx3 = prescribe(adm, "{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST\",\"quantity\":2}".formatted(MEDICINE));
        String rxId = JsonPath.read(rx, "$.data.prescription.id");
        String rx2Id = JsonPath.read(rx2, "$.data.prescription.id");
        String given = JsonPath.read(rx, "$.data.items[0].id");
        String held = JsonPath.read(rx2, "$.data.items[0].id");
        String noTimes = JsonPath.read(rx3, "$.data.items[0].id");
        String url = "/api/v1/treatments/admissions/" + adm + "/medication-status";

        // Before anything happens: active, waiting for pharmacy, due — nothing given.
        String before = mvc.perform(get(url).with(doctor())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(before, "$.data.lines[?(@.itemId == '" + given + "')].orderStatus")).containsExactly("ACTIVE");
        assertThat(JsonPath.<List<String>>read(before, "$.data.lines[?(@.itemId == '" + given + "')].pharmacyStatus")).containsExactly("PENDING");
        assertThat(JsonPath.<List<Integer>>read(before, "$.data.lines[?(@.itemId == '" + given + "')].nursing.given")).containsExactly(0);
        assertThat(JsonPath.<List<Integer>>read(before, "$.data.lines[?(@.itemId == '" + given + "')].nursing.dueNow")).containsExactly(1);
        assertThat(JsonPath.<List<String>>read(before, "$.data.lines[?(@.itemId == '" + given + "')].prescriberName")).containsExactly("Dr. Test Ward");
        assertThat(JsonPath.<List<Boolean>>read(before, "$.data.lines[?(@.itemId == '" + noTimes + "')].timesMissing")).containsExactly(true);

        // Pharmacy dispenses all of the first medicine: dispensed, still not given.
        mvc.perform(post("/api/v1/treatments/internal/dispensed").with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                                .claim("tokenType", "SERVICE")).authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prescriptionId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"totalDispensedQuantity\":3}]}".formatted(rxId, given)))
                .andExpect(status().isOk());
        String dispensed = mvc.perform(get(url).with(doctor())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(dispensed, "$.data.lines[?(@.itemId == '" + given + "')].pharmacyStatus")).containsExactly("DISPENSED");
        assertThat(JsonPath.<List<Integer>>read(dispensed, "$.data.lines[?(@.itemId == '" + given + "')].nursing.given")).containsExactly(0);

        // The nurse gives one and holds the other with a reason; the doctor sees both, with the reason and the nurse.
        String work = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String task1 = JsonPath.<List<String>>read(work, "$.data.patients[0].doses[?(@.prescriptionItemId == '" + given + "')].id").get(0);
        String task2 = JsonPath.<List<String>>read(work, "$.data.patients[0].doses[?(@.prescriptionItemId == '" + held + "')].id").get(0);
        record(task1, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 200);
        record(task2, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"HELD\",\"reason\":\"TEST: patient nil by mouth\"," + SCAN + "}", 200);
        String after = mvc.perform(get(url).with(doctor())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Integer>>read(after, "$.data.lines[?(@.itemId == '" + given + "')].nursing.given")).containsExactly(1);
        assertThat(JsonPath.<List<String>>read(after, "$.data.lines[?(@.itemId == '" + given + "')].nursing.last.byName")).containsExactly("TEST Nurse A");
        assertThat(JsonPath.<List<String>>read(after, "$.data.lines[?(@.itemId == '" + held + "')].nursing.last.outcome")).containsExactly("HELD");
        assertThat(JsonPath.<List<String>>read(after, "$.data.lines[?(@.itemId == '" + held + "')].nursing.last.reason")).containsExactly("TEST: patient nil by mouth");
        assertThat(JsonPath.<List<Integer>>read(after, "$.data.lines[?(@.itemId == '" + held + "')].nursing.given")).containsExactly(0);

        // The doctor stops the held medicine: order discontinued with the reason; what happened stays.
        mvc.perform(post("/api/v1/treatments/prescriptions/" + rx2Id + "/items/" + held + "/discontinue").with(doctor())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"TEST: not needed\"}")).andExpect(status().isOk());
        String stopped = mvc.perform(get(url).with(doctor())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(stopped, "$.data.lines[?(@.itemId == '" + held + "')].orderStatus")).containsExactly("DISCONTINUED");
        assertThat(JsonPath.<List<String>>read(stopped, "$.data.lines[?(@.itemId == '" + held + "')].orderStatusReason")).containsExactly("TEST: not needed");
        assertThat(JsonPath.<List<Integer>>read(stopped, "$.data.lines[?(@.itemId == '" + held + "')].nursing.held")).containsExactly(1);

        // The ward-round list counts the same events.
        String overview = mvc.perform(post("/api/v1/treatments/admissions/overview").with(doctor()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"admissions\":[{\"admissionId\":\"%s\",\"encounterId\":\"%s\"}]}".formatted(adm, encounterOf.get(adm))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(overview, "$.data[0].givenToday")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(overview, "$.data[0].heldToday")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(overview, "$.data[0].activeMedicines")).isEqualTo(2);
        // Phase 23: the discharge-summary source of the admission carries the same medicine statuses (service token only).
        var svc = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
        String source = mvc.perform(get("/api/v1/treatments/internal/summary-source/admissions/" + adm + "?encounterId=" + encounterOf.get(adm)).with(svc)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(source, "$.data.encounters")).hasSize(1);
        assertThat(JsonPath.<List<Integer>>read(source, "$.data.medications.lines[?(@.itemId == '" + given + "')].nursing.given")).containsExactly(1);
        mvc.perform(get("/api/v1/treatments/internal/summary-source/admissions/" + adm).with(doctor())).andExpect(status().isForbidden());
        // A nurse without treatment.read cannot use the doctor's list.
        mvc.perform(post("/api/v1/treatments/admissions/overview").with(user(NURSE_A, "TEST Nurse A", "treatment.medication.administer"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"admissions\":[]}")).andExpect(status().isForbidden());
    }

    @Test
    void retriedRequestReturnsTheFirstResultAndAStaleScreenIsRefused() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));
        Instant due = Instant.now().plus(5, ChronoUnit.MINUTES);
        prescribe(adm, ("{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST once\",\"durationDays\":1,"
                + "\"quantity\":1,\"administrationTimes\":\"%s\"}").formatted(MEDICINE, hhmm(due)));
        String list = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A")))
                .andReturn().getResponse().getContentAsString();
        String task = JsonPath.read(list, "$.data.patients[0].doses[0].id");
        Integer version = JsonPath.read(list, "$.data.patients[0].doses[0].version");

        mvc.perform(post("/api/v1/treatments/nursing/dose-tasks/" + task + "/claim").with(nurse(NURSE_A, "TEST Nurse A"))).andExpect(status().isOk());
        // The screen was opened before the claim: its version is stale.
        assertThat((String) JsonPath.read(record(task, nurse(NURSE_A, "TEST Nurse A"),
                "{\"outcome\":\"GIVEN\",\"expectedVersion\":%d,%s}".formatted(version, SCAN), 409), "$.code")).isEqualTo("DOSE_CHANGED");
        String key = "test-retry-" + UUID.randomUUID();
        String first = record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\",\"idempotencyKey\":\"%s\",%s}".formatted(key, SCAN), 200);
        String again = record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\",\"idempotencyKey\":\"%s\",%s}".formatted(key, SCAN), 200);
        assertThat((String) JsonPath.read(again, "$.data.administrationId")).isEqualTo(JsonPath.read(first, "$.data.administrationId"));
        // A different request for the same dose is told it was already recorded, and by whom.
        String dup = record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 409);
        assertThat((String) JsonPath.read(dup, "$.message")).contains("already recorded").contains("TEST Nurse A");
        assertThat(jdbc.queryForObject("select count(*) from medication_administrations where dose_task_id = ?", Integer.class, UUID.fromString(task)))
                .isEqualTo(1);
        // Manual identification needs a reason; it is kept on the chart entry.
        assertThat(jdbc.queryForObject("select identification from medication_administrations where dose_task_id = ?", String.class,
                UUID.fromString(task))).isEqualTo("SCAN");
    }

    @Test
    void discontinuingOrHoldingAnOrderUpdatesTheQueueAndAStaleScreenCannotGiveIt() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));
        Instant due = Instant.now().plus(15, ChronoUnit.MINUTES);
        String rx = prescribe(adm, ("{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST BD\",\"durationDays\":3,"
                + "\"quantity\":6,\"administrationTimes\":\"%s,%s\"}").formatted(MEDICINE, hhmm(due), hhmm(due.plus(12, ChronoUnit.HOURS))));
        String prescription = JsonPath.read(rx, "$.data.prescription.id");
        String item = JsonPath.read(rx, "$.data.items[0].id");
        String list = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A"))).andReturn().getResponse().getContentAsString();
        String task = JsonPath.read(list, "$.data.patients[0].doses[0].id");

        // Hold: the due dose leaves the queue; the nurse's open screen cannot give it.
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescription + "/items/" + item + "/hold").with(doctor())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"TEST: awaiting potassium result\"}"))
                .andExpect(status().isOk());
        assertThat((String) JsonPath.read(record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 409), "$.code"))
                .isEqualTo("DOSE_NO_LONGER_DUE");
        String held = mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A"))).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(held, "$.data.patients[0].attention[0].attention")).startsWith("On hold");
        // Resume: the same dose is due again (no duplicate task).
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescription + "/items/" + item + "/resume").with(doctor())).andExpect(status().isOk());
        record(task, nurse(NURSE_A, "TEST Nurse A"), "{\"outcome\":\"GIVEN\"," + SCAN + "}", 200);

        // Discontinue: future doses are cancelled; the given dose stays on the chart.
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescription + "/items/" + item + "/discontinue").with(doctor())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"TEST: changed to another medicine\"}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ? and status = 'SCHEDULED'",
                Integer.class, UUID.fromString(item))).isZero();
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ? and status = 'GIVEN'",
                Integer.class, UUID.fromString(item))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ?", Integer.class,
                UUID.fromString(item))).isEqualTo(jdbc.queryForObject("select count(distinct due_at) from medication_dose_tasks where prescription_item_id = ?",
                Integer.class, UUID.fromString(item)));
    }

    @Test
    void transferMovesTheQueueToTheReceivingWardAndAnInfusionContinuesAcrossShifts() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));   // morning nurse, General Ward
        covers.put(NURSE_B, List.of(SURGICAL_WARD));  // surgical ward nurse
        String rx = prescribe(adm, ("{\"medicineId\":\"%s\",\"dose\":\"TEST volume as ordered\",\"route\":\"IV\",\"frequency\":\"TEST continuous\","
                + "\"durationDays\":1,\"quantity\":1,\"infusion\":true,\"infusionRate\":\"TEST rate (synthetic)\",\"infusionVolume\":\"TEST volume (synthetic)\"}")
                .formatted(SALINE));
        String item = JsonPath.read(rx, "$.data.items[0].id");
        // An infusion must be IV and inpatient; a nurse of another ward cannot start it.
        mvc.perform(post("/api/v1/treatments/prescription-items/" + item + "/infusions").with(nurse(NURSE_B, "TEST Nurse B"))
                        .contentType(MediaType.APPLICATION_JSON).content("{" + SCAN + "}"))
                .andExpect(status().isForbidden());
        String started = mvc.perform(post("/api/v1/treatments/prescription-items/" + item + "/infusions").with(nurse(NURSE_A, "TEST Nurse A"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rateObserved\":\"TEST as ordered\",\"siteCondition\":\"TEST clean\"," + SCAN + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("RUNNING"))
                .andExpect(jsonPath("$.data.orderedRate").value("TEST rate (synthetic)"))
                .andReturn().getResponse().getContentAsString();
        String infusion = JsonPath.read(started, "$.data.id");
        // Shift change: starting it again (a second infusion) is refused.
        mvc.perform(post("/api/v1/treatments/prescription-items/" + item + "/infusions").with(nurse(NURSE_A, "TEST Nurse A"))
                        .contentType(MediaType.APPLICATION_JSON).content("{" + SCAN + "}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INFUSION_ALREADY_RUNNING"));

        // Transfer to the Surgical Ward: the queue (and the running infusion) moves; the General Ward nurse loses access.
        wardOf.put(adm, SURGICAL_WARD);
        mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.patients.length()").value(0));
        mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_B, "TEST Nurse B")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.patients[0].infusions[0].id").value(infusion));
        mvc.perform(post("/api/v1/treatments/infusions/" + infusion + "/events").with(nurse(NURSE_A, "TEST Nurse A"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventType\":\"MONITORED\",\"note\":\"TEST\"}"))
                .andExpect(status().isForbidden());
        // The receiving nurse continues monitoring the same infusion, then completes it.
        mvc.perform(post("/api/v1/treatments/infusions/" + infusion + "/events").with(nurse(NURSE_B, "TEST Nurse B"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventType\":\"PAUSED\"}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        mvc.perform(post("/api/v1/treatments/infusions/" + infusion + "/events").with(nurse(NURSE_B, "TEST Nurse B"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventType\":\"MONITORED\",\"rateObserved\":\"TEST as ordered\",\"siteCondition\":\"TEST no swelling\"}"))
                .andExpect(status().isOk());
        String done = mvc.perform(post("/api/v1/treatments/infusions/" + infusion + "/events").with(nurse(NURSE_B, "TEST Nurse B"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventType\":\"COMPLETED\",\"volumeInfused\":\"TEST full volume\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();
        List<String> authors = JsonPath.read(done, "$.data.events[*].recordedByName");
        assertThat(authors).containsExactly("TEST Nurse A", "TEST Nurse B", "TEST Nurse B");
        assertThat(jdbc.queryForObject("select count(*) from infusions where prescription_item_id = ?", Integer.class, UUID.fromString(item))).isEqualTo(1);
        mvc.perform(post("/api/v1/treatments/infusions/" + infusion + "/events").with(nurse(NURSE_B, "TEST Nurse B"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"eventType\":\"MONITORED\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INFUSION_ENDED"));
    }

    /**
     * Ten simulated days with a controlled clock (nothing is backdated): the queue generates each day's doses from the
     * order, never more than one per scheduled time, and stops at the order's end. Discharge cancels what is left.
     */
    @Test
    void tenDayScheduleProducesExactlyOneTaskPerScheduledTimeAndDischargeClosesTheQueue() throws Exception {
        UUID adm = admit(GENERAL_WARD);
        covers.put(NURSE_A, List.of(GENERAL_WARD));
        Instant start = Instant.now();
        LocalTime t1 = start.atZone(IST).toLocalTime().plusMinutes(30).truncatedTo(ChronoUnit.MINUTES);
        LocalTime t2 = t1.plusHours(8);
        String rx = prescribe(adm, ("{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST twice daily\",\"durationDays\":10,"
                + "\"quantity\":20,\"administrationTimes\":\"%s,%s\"}").formatted(MEDICINE, t1, t2));
        String item = JsonPath.read(rx, "$.data.items[0].id");
        for (int day = 0; day <= 11; day++) {
            care.useClock(Clock.fixed(start.plus(Duration.ofDays(day)), ZoneOffset.UTC));
            mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A"))).andExpect(status().isOk());
            mvc.perform(get("/api/v1/treatments/nursing/worklist").with(nurse(NURSE_A, "TEST Nurse A"))).andExpect(status().isOk()); // a refresh adds nothing
        }
        int tasks = jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ?", Integer.class, UUID.fromString(item));
        int distinct = jdbc.queryForObject("select count(distinct due_at) from medication_dose_tasks where prescription_item_id = ?", Integer.class, UUID.fromString(item));
        assertThat(tasks).isEqualTo(distinct).isEqualTo(20); // 10 days × 2 times, within start and stop
        Instant stop = jdbc.queryForObject("select stop_at from prescription_items where id = ?", java.sql.Timestamp.class, UUID.fromString(item)).toInstant();
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ? and due_at >= ?", Integer.class,
                UUID.fromString(item), java.sql.Timestamp.from(stop))).isZero();

        // Discharge (admission-service calls close): remaining doses are no longer due; nothing is deleted.
        mvc.perform(post("/api/v1/treatments/internal/nursing/admissions/" + adm + "/close")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "admission-service"))
                                .authorities(new SimpleGrantedAuthority("internal.service")))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ? and status = 'SCHEDULED'",
                Integer.class, UUID.fromString(item))).isZero();
        assertThat(jdbc.queryForObject("select count(*) from medication_dose_tasks where prescription_item_id = ?", Integer.class, UUID.fromString(item)))
                .isEqualTo(20);
    }
}

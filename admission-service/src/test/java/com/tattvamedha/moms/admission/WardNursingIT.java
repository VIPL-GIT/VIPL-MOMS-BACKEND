package com.tattvamedha.moms.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedReference;
import com.tattvamedha.moms.admission.service.NursingService;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
 * Phase 21: ward-based, shift-aware nursing against real PostgreSQL. No patient is ever assigned to a nurse: access
 * comes from the roster (coverage of the patient's current ward, now). All people, wards and patients are synthetic.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class WardNursingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID DEPT = UUID.randomUUID();
    static final UUID BED_TARIFF = UUID.randomUUID();
    final UUID NURSE_A = UUID.randomUUID();   // General Ward, morning
    final UUID NURSE_B = UUID.randomUUID();   // Surgical Ward
    final UUID NURSE_C = UUID.randomUUID();   // temporary cover of both wards
    final UUID NURSE_E = UUID.randomUUID();   // General Ward, evening
    final UUID SENIOR = UUID.randomUUID();    // hospital-wide supervisor
    final Map<UUID, String> NAMES = Map.of(NURSE_A, "TEST Nurse A", NURSE_B, "TEST Nurse B", NURSE_C, "TEST Nurse C",
            NURSE_E, "TEST Nurse E", SENIOR, "TEST Senior Nurse D", DOCTOR, "Dr. TEST");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired NursingService nursing;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean InternalServiceClient client;

    final Map<UUID, Boolean> beds = new ConcurrentHashMap<>();

    @BeforeEach
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-" + inv.getArgument(1).toString().substring(0, 4), "MRN-T", "TEST Patient " + inv.getArgument(1).toString().substring(0, 4),
                "FEMALE", LocalDate.of(1975, 3, 3), "O_POS", null, "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            return new ClinicianRef(id, TENANT, NAMES.getOrDefault(id, "TEST Staff"), id.equals(DOCTOR) ? "DOCTOR" : "NURSE", "ACTIVE", true, true, List.of(DEPT));
        });
        when(references.price(any(), eq(BED_TARIFF), any(), any())).thenReturn(new PriceRef(BED_TARIFF, "BED-T", "TEST bed", "BED_CHARGE", null,
                "GENERAL", LocalDate.now(), new BigDecimal("100.00"), BigDecimal.ZERO, "999311", true, "TARIFF"));
        when(client.getOptional(eq("hospital-service"), anyString(), any(), any(), any())).thenAnswer(inv -> {
            String path = inv.getArgument(1);
            UUID bedId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
            return Optional.of(new BedReference(bedId, "B-" + bedId.toString().substring(0, 4), "STANDARD", "AVAILABLE", null, true,
                    UUID.randomUUID(), "R-1", "Room 1", "GENERAL_WARD", DEPT, UUID.randomUUID(), "First floor", HOSPITAL, "Main campus", "Block A", null));
        });
    }

    @AfterEach
    void realTime() {
        nursing.useClock(Clock.systemUTC());
    }

    JwtRequestPostProcessor as(UUID staffId, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.nameUUIDFromBytes(staffId.toString().getBytes()).toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("staffId", staffId.toString()).claim("username", NAMES.getOrDefault(staffId, "x"))
                        .claim("displayName", NAMES.getOrDefault(staffId, "TEST Staff")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor admin() {
        return as(UUID.randomUUID(), HOSPITAL, "admission.read", "admission.ward.manage", "admission.admit", "admission.transfer",
                "admission.discharge", "nursing.coverage.manage", "nursing.wristband.manage");
    }

    JwtRequestPostProcessor nurse(UUID id) {
        return as(id, HOSPITAL, "admission.read", "admission.nursing.manage", "treatment.medication.administer", "nursing.wristband.manage");
    }

    JwtRequestPostProcessor senior(boolean supervise) {
        return supervise ? as(SENIOR, HOSPITAL, "admission.read", "admission.nursing.manage", "treatment.medication.administer", "nursing.supervise")
                : as(SENIOR, HOSPITAL, "admission.read", "admission.nursing.manage", "treatment.medication.administer");
    }

    String call(String method, String url, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        var b = method.equals("GET") ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
        return mvc.perform(b.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    String ward(String name) throws Exception {
        return JsonPath.read(call("POST", "/api/v1/admissions/wards", admin(),
                "{\"code\":\"T%d\",\"name\":\"%s\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\",\"bedChargeServiceId\":\"%s\"}"
                        .formatted(System.nanoTime() % 1000000, name, BED_TARIFF), 201), "$.data.id");
    }

    String bed(String ward) throws Exception {
        return JsonPath.read(call("POST", "/api/v1/admissions/ward-beds", admin(), "{\"wardId\":\"%s\",\"bedId\":\"%s\"}".formatted(ward, UUID.randomUUID()), 201), "$.data.id");
    }

    String admit(String ward, String bed) throws Exception {
        return JsonPath.read(call("POST", "/api/v1/admissions/admissions", admin(), """
                {"patientId":"%s","admissionType":"ELECTIVE","admissionSource":"OPD","admittingDoctorId":"%s","departmentId":"%s",
                 "wardId":"%s","wardBedId":"%s","provisionalDiagnosis":"TEST synthetic"}""".formatted(UUID.randomUUID(), DOCTOR, DEPT, ward, bed), 201),
                "$.data.admission.id");
    }

    String cover(UUID staff, String role, String type, boolean wide, List<String> wards, Instant from, Instant to, int expected) throws Exception {
        String wardJson = wards.stream().map(w -> "\"" + w + "\"").reduce((a, b) -> a + "," + b).orElse("");
        return call("POST", "/api/v1/admissions/nursing/coverage", admin(), ("{\"staffId\":\"%s\",\"coverageRole\":\"%s\",\"coverageType\":\"%s\","
                + "\"hospitalWide\":%s,\"wardIds\":[%s],\"shiftName\":\"TEST shift\",\"startsAt\":\"%s\",\"endsAt\":\"%s\"}")
                .formatted(staff, role, type, wide, wardJson, from, to), expected);
    }

    List<String> myPatients(JwtRequestPostProcessor who) throws Exception {
        return JsonPath.read(call("GET", "/api/v1/admissions/nursing/my-patients", who, null, 200), "$.data[*].admissionId");
    }

    @Test
    void wardCoverageDecidesWhoSeesAndCaresForAPatientAndMovesWithShiftsAndTransfers() throws Exception {
        String general = ward("TEST General Ward");
        String surgical = ward("TEST Surgical Ward");
        String p1 = admit(general, bed(general));
        String p2 = admit(surgical, bed(surgical));
        String freeSurgicalBed = bed(surgical);
        Instant now = Instant.now();

        cover(NURSE_A, "WARD_NURSE", "REGULAR", false, List.of(general), now.minus(1, ChronoUnit.HOURS), now.plus(7, ChronoUnit.HOURS), 201);
        cover(NURSE_B, "WARD_NURSE", "REGULAR", false, List.of(surgical), now.minus(1, ChronoUnit.HOURS), now.plus(7, ChronoUnit.HOURS), 201);
        // A ward nurse cannot cover the whole hospital; a nurse cannot be on two rosters at once (except emergency cover).
        assertThat((String) JsonPath.read(cover(NURSE_C, "WARD_NURSE", "REGULAR", true, List.of(), now, now.plus(8, ChronoUnit.HOURS), 422), "$.code"))
                .isEqualTo("HOSPITAL_WIDE_NOT_ALLOWED");
        assertThat((String) JsonPath.read(cover(NURSE_A, "WARD_NURSE", "REGULAR", false, List.of(surgical), now, now.plus(2, ChronoUnit.HOURS), 409), "$.code"))
                .isEqualTo("COVERAGE_OVERLAP");
        cover(SENIOR, "SUPERVISOR", "REGULAR", true, List.of(), now.minus(1, ChronoUnit.HOURS), now.plus(11, ChronoUnit.HOURS), 201);

        // Nurse A sees the General Ward patient only; Nurse B the Surgical Ward patient only.
        assertThat(myPatients(nurse(NURSE_A))).containsExactly(p1);
        assertThat(myPatients(nurse(NURSE_B))).containsExactly(p2);
        // Hospital-wide supervisor cover counts only with the supervise permission.
        // (Other tests admit patients to the same hospital, so the hospital-wide view includes them too.)
        assertThat(myPatients(senior(true))).contains(p1, p2);
        assertThat(myPatients(senior(false))).isEmpty();
        // Another hospital of the same organisation: nothing (no coverage there, and no data of this hospital).
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/admissions/nursing/my-patients",
                as(NURSE_A, OTHER_HOSPITAL, "admission.read", "admission.nursing.manage"), null, 200), "$.data")).isEmpty();

        // Care actions follow coverage: A can record an observation for P1; B cannot; a physician with the exemption can.
        String obs = "{\"observationType\":\"VITALS\",\"summary\":\"TEST synthetic vitals\"}";
        String recorded = call("POST", "/api/v1/admissions/admissions/" + p1 + "/observations", nurse(NURSE_A), obs, 201);
        assertThat((String) JsonPath.read(recorded, "$.data.recordedByName")).isEqualTo("TEST Nurse A");
        assertThat((String) JsonPath.read(call("POST", "/api/v1/admissions/admissions/" + p1 + "/observations", nurse(NURSE_B), obs, 403), "$.code"))
                .isEqualTo("NOT_ON_WARD_COVERAGE");
        call("POST", "/api/v1/admissions/admissions/" + p1 + "/observations",
                as(DOCTOR, HOSPITAL, "admission.read", "admission.nursing.manage", "nursing.coverage.exempt"), obs, 201);

        // Temporary cover of both wards.
        cover(NURSE_C, "WARD_NURSE", "TEMPORARY", false, List.of(general, surgical), now.minus(10, ChronoUnit.MINUTES), now.plus(2, ChronoUnit.HOURS), 201);
        assertThat(myPatients(nurse(NURSE_C))).containsExactlyInAnyOrder(p1, p2);

        // Transfer P1 to the Surgical Ward: the receiving ward's nurse sees P1, the General Ward nurse no longer does.
        call("POST", "/api/v1/admissions/admissions/" + p1 + "/transfer", admin(),
                "{\"wardBedId\":\"%s\",\"reason\":\"TEST post-operative care\"}".formatted(freeSurgicalBed), 200);
        assertThat(myPatients(nurse(NURSE_A))).isEmpty();
        assertThat(myPatients(nurse(NURSE_B))).containsExactlyInAnyOrder(p1, p2);
        call("POST", "/api/v1/admissions/admissions/" + p1 + "/observations", nurse(NURSE_A), obs, 403);
        // The receiving ward's on-duty staff were alerted.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ?", Integer.class,
                "%ward-transfer:" + p1 + "%")).isEqualTo(1);
        // Earlier observations keep their author after the move.
        assertThat(jdbc.queryForObject("select count(*) from nursing_observations where admission_id = ?::uuid and recorded_by_name = 'TEST Nurse A'",
                Integer.class, p1)).isEqualTo(1);

        // Staffing overview: the General Ward now has no patients; nothing is flagged for it.
        String staffing = call("GET", "/api/v1/admissions/nursing/staffing", admin(), null, 200);
        List<Integer> surgicalPatients = JsonPath.read(staffing, "$.data.wards[?(@.wardId == '" + surgical + "')].inpatients");
        assertThat(surgicalPatients).containsExactly(2);
        List<String> wide = JsonPath.read(staffing, "$.data.hospitalWideSupervisors[*].staffName");
        assertThat(wide).containsExactly("TEST Senior Nurse D");

        // Internal access check (treatment-service asks before charting a dose).
        String access = mvc.perform(get("/api/v1/admissions/internal/nursing/access?admissionId=" + p1 + "&staffId=" + NURSE_B)
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "treatment-service"))
                                .authorities(new SimpleGrantedAuthority("internal.service")))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(access, "$.data.covered")).isTrue();

        // The shift ends: the same nurse no longer sees or acts on the ward (nothing was "handed" to her personally).
        nursing.useClock(Clock.fixed(now.plus(Duration.ofHours(8)), ZoneOffset.UTC));
        assertThat(myPatients(nurse(NURSE_B))).isEmpty();
        call("POST", "/api/v1/admissions/admissions/" + p2 + "/observations", nurse(NURSE_B), obs, 403);
        assertThat(myPatients(senior(true))).contains(p1, p2); // supervisor still on duty
    }

    @Test
    void wristbandIdentifiesThePatientButScanningAloneNeverGrantsAccess() throws Exception {
        String general = ward("TEST Band Ward");
        String other = ward("TEST Other Ward");
        String p1 = admit(general, bed(general));
        Instant now = Instant.now();
        cover(NURSE_A, "WARD_NURSE", "REGULAR", false, List.of(general), now.minus(1, ChronoUnit.HOURS), now.plus(6, ChronoUnit.HOURS), 201);
        cover(NURSE_B, "WARD_NURSE", "REGULAR", false, List.of(other), now.minus(1, ChronoUnit.HOURS), now.plus(6, ChronoUnit.HOURS), 201);

        String issued = call("POST", "/api/v1/admissions/admissions/" + p1 + "/wristbands", admin(), "{}", 201);
        String code = JsonPath.read(issued, "$.data.code");
        String bandId = JsonPath.read(issued, "$.data.id");
        assertThat(code).startsWith("WB1.").doesNotContain("UHID");
        String scan = call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"code\":\"%s\"}".formatted(code), 200);
        assertThat((String) JsonPath.read(scan, "$.data.admissionId")).isEqualTo(p1);
        assertThat((String) JsonPath.read(scan, "$.data.dateOfBirth")).isEqualTo("1975-03-03");
        // A valid band scanned by a nurse of another ward is refused, and the refusal is audited.
        assertThat((String) JsonPath.read(call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_B), "{\"code\":\"%s\"}".formatted(code), 403), "$.code"))
                .isEqualTo("NOT_ON_WARD_COVERAGE");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%WRISTBAND_SCAN_REFUSED%'", Integer.class)).isPositive();
        call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"code\":\"WB1.NOTAREALCODE\"}", 404);

        // Print, reprint; replacing needs a reason and the old band stops working.
        call("POST", "/api/v1/admissions/wristbands/" + bandId + "/printed", admin(), null, 200);
        assertThat((Integer) JsonPath.read(call("POST", "/api/v1/admissions/wristbands/" + bandId + "/printed", admin(), null, 200), "$.data.printCount")).isEqualTo(2);
        call("POST", "/api/v1/admissions/admissions/" + p1 + "/wristbands", admin(), "{}", 422);
        String replaced = call("POST", "/api/v1/admissions/admissions/" + p1 + "/wristbands", admin(), "{\"reason\":\"TEST band damaged\"}", 201);
        String newCode = JsonPath.read(replaced, "$.data.code");
        assertThat(newCode).isNotEqualTo(code);
        assertThat((String) JsonPath.read(call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"code\":\"%s\"}".formatted(code), 409), "$.code"))
                .isEqualTo("WRISTBAND_REPLACED");
        call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"code\":\"%s\"}".formatted(newCode.toLowerCase()), 200);

        // Manual identification is a controlled path: a reason is required and recorded.
        call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"admissionId\":\"%s\"}".formatted(p1), 422);
        assertThat((Boolean) JsonPath.read(call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A),
                "{\"admissionId\":\"%s\",\"manualReason\":\"TEST scanner unavailable\"}".formatted(p1), 200), "$.data.manual")).isTrue();

        // A closed admission's band no longer resolves to active care.
        call("POST", "/api/v1/admissions/admissions/" + p1 + "/cancel", admin(), "{\"reason\":\"TEST entered in error\"}", 200);
        assertThat((String) JsonPath.read(call("POST", "/api/v1/admissions/nursing/scan", nurse(NURSE_A), "{\"code\":\"%s\"}".formatted(newCode), 409), "$.code"))
                .isEqualTo("WRISTBAND_NOT_ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from admission_wristbands where admission_id = ?::uuid and status = 'ACTIVE'", Integer.class, p1)).isZero();
    }

    @Test
    void handoverIsWrittenByTheOutgoingShiftAndAcknowledgedByAnIncomingNurseOfThatWard() throws Exception {
        String general = ward("TEST Handover Ward");
        String other = ward("TEST Far Ward");
        String p1 = admit(general, bed(general));
        String elsewhere = admit(other, bed(other));
        Instant now = Instant.now();
        cover(NURSE_A, "WARD_NURSE", "REGULAR", false, List.of(general), now.minus(7, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS), 201);
        cover(NURSE_E, "WARD_NURSE", "REGULAR", false, List.of(general), now.minus(5, ChronoUnit.MINUTES), now.plus(8, ChronoUnit.HOURS), 201);
        cover(NURSE_B, "WARD_NURSE", "REGULAR", false, List.of(other), now.minus(1, ChronoUnit.HOURS), now.plus(6, ChronoUnit.HOURS), 201);

        call("POST", "/api/v1/admissions/nursing/handovers", nurse(NURSE_A),
                "{\"wardId\":\"%s\",\"notes\":[{\"admissionId\":\"%s\",\"note\":\"TEST\"}]}".formatted(general, elsewhere), 422);
        String h = call("POST", "/api/v1/admissions/nursing/handovers", nurse(NURSE_A),
                "{\"wardId\":\"%s\",\"shiftName\":\"TEST Morning\",\"summary\":\"TEST synthetic handover\",\"notes\":[{\"admissionId\":\"%s\",\"note\":\"TEST infusion running; recheck site\"}]}"
                        .formatted(general, p1), 201);
        String id = JsonPath.read(h, "$.data.id");
        assertThat((Integer) JsonPath.read(h, "$.data.patientsCount")).isEqualTo(1);
        // The author cannot acknowledge it; a nurse of another ward cannot either; the incoming nurse does.
        call("POST", "/api/v1/admissions/nursing/handovers/" + id + "/acknowledge", nurse(NURSE_A), "{}", 422);
        call("POST", "/api/v1/admissions/nursing/handovers/" + id + "/acknowledge", nurse(NURSE_B), "{}", 403);
        String ack = call("POST", "/api/v1/admissions/nursing/handovers/" + id + "/acknowledge", nurse(NURSE_E), "{\"note\":\"TEST received\"}", 200);
        assertThat((String) JsonPath.read(ack, "$.data.acknowledgedByName")).isEqualTo("TEST Nurse E");
        assertThat((String) JsonPath.read(ack, "$.data.handedOverByName")).isEqualTo("TEST Nurse A");
        call("POST", "/api/v1/admissions/nursing/handovers/" + id + "/acknowledge", nurse(NURSE_E), "{}", 409);
        // The incoming nurse's list shows it; the far ward's nurse does not see it.
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/admissions/nursing/handovers", nurse(NURSE_E), null, 200), "$.data[*].id")).contains(id);
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/admissions/nursing/handovers", nurse(NURSE_B), null, 200), "$.data[*].id")).doesNotContain(id);
        call("GET", "/api/v1/admissions/nursing/handovers?wardId=" + general, nurse(NURSE_B), null, 403);
    }
}

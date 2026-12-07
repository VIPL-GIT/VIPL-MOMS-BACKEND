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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedReference;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BillingBalance;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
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

/** Flows H, K (emergency) and L against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class IpdFlowIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID DEPT = UUID.randomUUID();
    static final UUID BED_TARIFF = UUID.randomUUID();
    final AtomicBoolean billingCleared = new AtomicBoolean(false);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean InternalServiceClient client;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-X", "MRN-X", "Patient " + inv.getArgument(1).toString().substring(0, 4), "MALE", LocalDate.of(1980, 1, 1), "O_POS", "9000000000", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                "Dr. Rao", "DOCTOR", "ACTIVE", true, true, List.of(DEPT)));
        when(references.price(any(), eq(BED_TARIFF), any(), any())).thenReturn(new PriceRef(BED_TARIFF, "BED-GEN", "General ward bed",
                "BED_CHARGE", null, "GENERAL", LocalDate.now(), new BigDecimal("1500.00"), BigDecimal.ZERO, "999311", true, "TARIFF"));
        when(client.getOptional(eq("hospital-service"), anyString(), any(), any(), any())).thenAnswer(inv -> {
            String path = inv.getArgument(1);
            if (path.endsWith("/beds")) {
                // Facility register list (location refresh): the beds this test placed in known rooms.
                return Optional.of(ROOMS.entrySet().stream().map(e -> reference(e.getKey(), e.getValue())).toList());
            }
            UUID bedId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
            return Optional.of(ROOMS.containsKey(bedId) ? reference(bedId, ROOMS.get(bedId))
                    : new BedReference(bedId, "B-" + bedId.toString().substring(0, 4), "STANDARD", "AVAILABLE", null, true,
                    UUID.randomUUID(), "R-101", "Room 101", "GENERAL_WARD", DEPT, UUID.randomUUID(), "First floor", HOSPITAL,
                    "Main campus", "Block A", null, null));
        });
        when(client.getOptional(eq("billing-service"), anyString(), any(), any(), any())).thenAnswer(inv -> Optional.of(ApiResponse.ok(
                billingCleared.get() ? new BillingBalance(null, BigDecimal.ZERO, new BigDecimal("4500"), new BigDecimal("4500"), BigDecimal.ZERO, BigDecimal.ZERO, true)
                        : new BillingBalance(null, BigDecimal.ZERO, new BigDecimal("4500"), BigDecimal.ZERO, new BigDecimal("4500"), BigDecimal.ZERO, false))));
    }

    /** Beds placed in known rooms by a test: bed id -> room number. */
    static final java.util.Map<UUID, String> ROOMS = new java.util.concurrent.ConcurrentHashMap<>();
    static volatile String floorName = "First floor";

    static BedReference reference(UUID bedId, String roomNumber) {
        return new BedReference(bedId, "B" + bedId.toString().substring(0, 3).toUpperCase(), "ICU_BED", "AVAILABLE", null, true,
                UUID.nameUUIDFromBytes(("room-" + roomNumber).getBytes()), roomNumber, roomNumber.equals("205") ? "General" : null,
                "GENERAL_WARD", DEPT, UUID.nameUUIDFromBytes("floor".getBytes()), floorName, HOSPITAL, "Main Campus", "Block A", null, null);
    }

    static JwtRequestPostProcessor staff() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", DOCTOR.toString()).claim("username", "ipd"))
                .authorities(Arrays.stream(new String[]{"admission.read", "admission.ward.manage", "admission.admit", "admission.transfer",
                        "admission.discharge", "admission.nursing.manage", "pharmacy.dispense", "pharmacy.return.process", "emergency.manage",
                        "admission.housekeeping.update"}).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    private String post200(String url, String body, int expected) throws Exception {
        var r = mvc.perform(post(url).with(staff()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expected)).andReturn();
        return r.getResponse().getContentAsString();
    }

    private String admitJson(UUID patient, String ward, String bed, String erVisit) {
        return """
                {"patientId":"%s","admissionType":"EMERGENCY","admissionSource":"EMERGENCY","admittingDoctorId":"%s",
                 "departmentId":"%s","wardId":"%s","wardBedId":"%s","provisionalDiagnosis":"Acute appendicitis"%s}"""
                .formatted(patient, DOCTOR, DEPT, ward, bed, erVisit == null ? "" : ",\"emergencyVisitId\":\"" + erVisit + "\"");
    }

    @Test
    void emergencyAdmissionTransferAndDischarge() throws Exception {
        String ward = JsonPath.read(post200("/api/v1/admissions/wards",
                "{\"code\":\"GW-" + System.nanoTime() % 10000 + "\",\"name\":\"General Ward\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\",\"bedChargeServiceId\":\"" + BED_TARIFF + "\"}", 201), "$.data.id");
        List<String> beds = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            beds.add(JsonPath.read(post200("/api/v1/admissions/ward-beds",
                    "{\"wardId\":\"%s\",\"bedId\":\"%s\"}".formatted(ward, UUID.randomUUID()), 201), "$.data.id"));
        }

        UUID patient = UUID.randomUUID();
        String er = JsonPath.read(post200("/api/v1/admissions/emergency",
                "{\"patientId\":\"%s\",\"arrivalMode\":\"AMBULANCE\",\"chiefComplaint\":\"Severe abdominal pain\",\"medicoLegalCase\":true}".formatted(patient), 422)
                .replace("\"code\":\"MLC_NUMBER_REQUIRED\"", "\"code\":\"MLC_NUMBER_REQUIRED\",\"data\":{\"id\":\"x\"}"), "$.code");
        assertThat(er).isEqualTo("MLC_NUMBER_REQUIRED");
        String visit = JsonPath.read(post200("/api/v1/admissions/emergency",
                "{\"patientId\":\"%s\",\"arrivalMode\":\"AMBULANCE\",\"chiefComplaint\":\"Severe abdominal pain\"}".formatted(patient), 201), "$.data.id");
        post200("/api/v1/admissions/emergency/" + visit + "/assign-doctor", "{\"doctorId\":\"%s\"}".formatted(DOCTOR), 422); // triage first
        post200("/api/v1/admissions/emergency/" + visit + "/triage", "{\"triageLevel\":\"EMERGENT\",\"bayNumber\":\"ER-3\"}", 200);
        post200("/api/v1/admissions/emergency/" + visit + "/assign-doctor", "{\"doctorId\":\"%s\"}".formatted(DOCTOR), 200);

        // Concurrent admissions of two different patients into the same bed: exactly one wins.
        UUID rival = UUID.randomUUID();
        var pool = Executors.newFixedThreadPool(2);
        List<Callable<Integer>> race = List.of(
                () -> mvc.perform(post("/api/v1/admissions/admissions").with(staff()).contentType(MediaType.APPLICATION_JSON)
                        .content(admitJson(patient, ward, beds.get(0), visit))).andReturn().getResponse().getStatus(),
                () -> mvc.perform(post("/api/v1/admissions/admissions").with(staff()).contentType(MediaType.APPLICATION_JSON)
                        .content(admitJson(rival, ward, beds.get(0), null))).andReturn().getResponse().getStatus());
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : pool.invokeAll(race)) {
            statuses.add(f.get());
        }
        pool.shutdown();
        // Exactly one admission won the bed, so ward nurses get exactly one new-patient alert.
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events o where o.event_type = 'NOTIFICATION_STAFF_TASK_ASSIGNED'
                  and o.payload->'metadata'->>'audienceAuthority' = 'admission.nursing.manage'
                  and exists (select 1 from admissions a where a.patient_id in (?, ?) and o.idempotency_key like '%' || a.id::text || '%')""",
                Integer.class, patient, rival)).isEqualTo(1);
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("select count(*) from bed_occupancies where ward_bed_id = ?::uuid and released_at is null",
                Integer.class, beds.get(0))).isEqualTo(1);

        String admitted = jdbc.queryForObject("select patient_id::text from admissions where current_bed_id = ?::uuid", String.class, beds.get(0));
        UUID winner = UUID.fromString(admitted);
        String admission = jdbc.queryForObject("select id::text from admissions where patient_id = ?", String.class, winner);
        if (winner.equals(patient)) {
            assertThat(jdbc.queryForObject("select status from emergency_visits where id = ?::uuid", String.class, visit)).isEqualTo("ADMITTED");
        }
        // Same patient cannot be admitted twice.
        assertThat(JsonPath.<String>read(post200("/api/v1/admissions/admissions", admitJson(winner, ward, beds.get(1), null), 409), "$.code"))
                .isEqualTo("PATIENT_ALREADY_ADMITTED");
        // Phase 24: the admission opens its billing account; room charges are computed by billing from bed occupancy,
        // so no bed-day charge is posted from here any more.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "account-open:" + admission)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "charge:BED_DAY:" + admission + ":" + LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")))).isZero();

        // Transfer to bed 2; bed 1 goes to cleaning and cannot be allocated until ready.
        post200("/api/v1/admissions/admissions/" + admission + "/transfer", "{\"wardBedId\":\"%s\",\"reason\":\"Isolation needed\"}".formatted(beds.get(1)), 200);
        UUID third = UUID.randomUUID();
        assertThat(JsonPath.<String>read(post200("/api/v1/admissions/admissions", admitJson(third, ward, beds.get(0), null), 409), "$.code"))
                .isEqualTo("BED_NOT_READY");
        post200("/api/v1/admissions/ward-beds/" + beds.get(0) + "/housekeeping", "{\"status\":\"READY\"}", 200);
        post200("/api/v1/admissions/admissions", admitJson(third, ward, beds.get(0), null), 201);

        // Discharge gates: nursing, pharmacy and billing clearance.
        post200("/api/v1/admissions/admissions/" + admission + "/discharge/initiate",
                "{\"dischargeType\":\"ROUTINE\",\"finalDiagnosis\":\"Appendicitis, operated\",\"dischargeSummary\":\"Laparoscopic appendectomy, uneventful recovery.\"}", 200);
        assertThat(JsonPath.<String>read(post200("/api/v1/admissions/admissions/" + admission + "/discharge/complete", "", 422), "$.code"))
                .isEqualTo("NURSING_CLEARANCE_PENDING");
        post200("/api/v1/admissions/admissions/" + admission + "/discharge/clearances", "{\"clearance\":\"NURSING\"}", 200);
        post200("/api/v1/admissions/admissions/" + admission + "/discharge/clearances", "{\"clearance\":\"PHARMACY\"}", 200);
        assertThat(JsonPath.<String>read(post200("/api/v1/admissions/admissions/" + admission + "/discharge/complete", "", 422), "$.code"))
                .isEqualTo("BILLING_CLEARANCE_PENDING");
        billingCleared.set(true);
        post200("/api/v1/admissions/admissions/" + admission + "/discharge/complete", "", 200);
        assertThat(jdbc.queryForObject("select housekeeping_status from ward_beds where id = ?::uuid", String.class, beds.get(1))).isEqualTo("CLEANING");
        // The patient's Swastya accounts (own and family) are told when the stay begins and ends (local QA 5 Dec 2026).
        assertThat(jdbc.queryForList("select payload->'commonVariables'->>'update' from outbox_events where aggregate_id = ?::uuid "
                + "and event_type = 'NOTIFICATION_ADMISSION_UPDATE' order by created_at", String.class, admission))
                .containsExactly("Admitted to hospital", "Discharged from hospital");
        assertThat(jdbc.queryForObject("select count(*) from bed_occupancies where admission_id = ?::uuid and released_at is null",
                Integer.class, admission)).isZero();

        // Phase 24: billing reads the bed stays (ward, tariff class, times) to compute room charges.
        String occ = mvc.perform(get("/api/v1/admissions/internal/occupancy/" + admission)
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(occ, "$.data.intervals")).hasSize(2);
        assertThat(JsonPath.<String>read(occ, "$.data.status")).isEqualTo("DISCHARGED");
        assertThat(JsonPath.<Object>read(occ, "$.data.intervals[0].releasedAt")).isNotNull();
        assertThat(JsonPath.<Object>read(occ, "$.data.intervals[1].releasedAt")).isNotNull();

        // Phase 10: the admission history keeps every step, including the original bed after the transfer.
        String history = mvc.perform(get("/api/v1/admissions/internal/history/events?patientId=" + winner + "&hospitalId=" + HOSPITAL + "&limit=50")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(history, "$.data.events[*].eventType");
        assertThat(types).contains("ADMITTED", "BED_ASSIGNED", "BED_TRANSFERRED", "DISCHARGED");
        List<String> admissions = JsonPath.read(history, "$.data.events[?(@.category == 'ADMISSION')].admissionId");
        assertThat(admissions).isNotEmpty().allMatch(admission::equals);
        List<String> released = JsonPath.read(history, "$.data.events[?(@.eventType == 'BED_ASSIGNED')].status");
        assertThat(released).containsExactly("RELEASED"); // the first bed is still in the history, now released
        // Newest first: the discharge comes before the admission.
        assertThat(types.indexOf("DISCHARGED")).isLessThan(types.indexOf("ADMITTED"));
    }

    /** Phase 18: Ward → Room → Bed with readable locations, transfer history with the previous bed and the mover. */
    @Test
    void wardRoomBedLocationsAndTransferHistory() throws Exception {
        String ward = JsonPath.read(post200("/api/v1/admissions/wards",
                "{\"code\":\"GW2-" + System.nanoTime() % 10000 + "\",\"name\":\"General Ward\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\"}", 201), "$.data.id");
        UUID b1 = UUID.randomUUID(), b2 = UUID.randomUUID(), b3 = UUID.randomUUID();
        ROOMS.put(b1, "205");
        ROOMS.put(b2, "205");
        ROOMS.put(b3, "206");
        List<String> wardBeds = new ArrayList<>();
        for (UUID b : List.of(b1, b2, b3)) {
            String created = post200("/api/v1/admissions/ward-beds", "{\"wardId\":\"%s\",\"bedId\":\"%s\"}".formatted(ward, b), 201);
            assertThat(JsonPath.<String>read(created, "$.data.locationPath")).isEqualTo("Main Campus › Block A › First floor");
            wardBeds.add(JsonPath.read(created, "$.data.id"));
        }
        UUID room205 = UUID.nameUUIDFromBytes("room-205".getBytes());
        // Only the beds of the chosen room.
        String board = mvc.perform(get("/api/v1/admissions/bed-board").param("wardId", ward).param("roomId", room205.toString()).with(staff()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(board, "$.data[*].wardBedId")).containsExactlyInAnyOrder(wardBeds.get(0), wardBeds.get(1));
        assertThat(JsonPath.<String>read(board, "$.data[0].location"))
                .startsWith("Main Campus › Block A › First floor › General Ward › Room 205 · General › Bed ");

        // A bed that is not one of this hospital's ward beds is refused.
        post200("/api/v1/admissions/admissions", admitJson(UUID.randomUUID(), ward, UUID.randomUUID().toString(), null), 404);

        UUID patient = UUID.randomUUID();
        String admitted = post200("/api/v1/admissions/admissions", admitJson(patient, ward, wardBeds.get(0), null), 201);
        String admission = JsonPath.read(admitted, "$.data.admission.id");
        assertThat(JsonPath.<String>read(admitted, "$.data.currentLocation")).contains("General Ward › Room 205 · General › Bed ");
        assertThat(JsonPath.<String>read(admitted, "$.data.admission.wardName")).isEqualTo("General Ward");
        assertThat(JsonPath.<String>read(admitted, "$.data.admission.currentRoomNumber")).isEqualTo("205");

        String moved = post200("/api/v1/admissions/admissions/" + admission + "/transfer",
                "{\"wardBedId\":\"%s\",\"reason\":\"Needs a quieter room\"}".formatted(wardBeds.get(2)), 200);
        assertThat(JsonPath.<String>read(moved, "$.data.currentLocation")).contains("Room 206");
        assertThat(JsonPath.<String>read(moved, "$.data.bedHistory[1].fromLocation")).contains("Room 205");
        assertThat(JsonPath.<String>read(moved, "$.data.bedHistory[1].location")).contains("Room 206");
        assertThat(JsonPath.<String>read(moved, "$.data.bedHistory[1].transferReason")).isEqualTo("Needs a quieter room");
        assertThat(JsonPath.<String>read(moved, "$.data.bedHistory[1].movedByName")).isEqualTo("ipd");
        assertThat((Object) JsonPath.read(moved, "$.data.bedHistory[0].releasedAt")).isNotNull();
        // The list shows the current bed, not the old one.
        mvc.perform(get("/api/v1/admissions/admissions").param("patientId", patient.toString()).with(staff()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].currentRoomNumber").value("206"));

        // A renamed floor in the facility register reaches the ward board on refresh.
        floorName = "Second floor (renovated)";
        String sync = post200("/api/v1/admissions/ward-beds/sync-locations", "", 200);
        assertThat(JsonPath.<Integer>read(sync, "$.data.updated")).isGreaterThanOrEqualTo(3);
        mvc.perform(get("/api/v1/admissions/admissions/" + admission).with(staff()))
                .andExpect(jsonPath("$.data.currentLocation").value(org.hamcrest.Matchers.startsWith("Main Campus › Block A › Second floor (renovated) › General Ward › Room 206")));
        floorName = "First floor";
    }

    /** Phase 22c: correcting an admission needs admission.update and a reason; every changed field is kept. */
    @Test
    void editAdmissionDetailsKeepsChangeHistory() throws Exception {
        UUID newDept = UUID.randomUUID();
        when(references.activeDepartment(any(), eq(newDept))).thenReturn(new com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef(
                newDept, TENANT, HOSPITAL, "MED", "General Medicine", "ACTIVE"));
        String ward = JsonPath.read(post200("/api/v1/admissions/wards",
                "{\"code\":\"ED-" + System.nanoTime() % 10000 + "\",\"name\":\"Edit Ward\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\"}", 201), "$.data.id");
        String bed = JsonPath.read(post200("/api/v1/admissions/ward-beds", "{\"wardId\":\"%s\",\"bedId\":\"%s\"}".formatted(ward, UUID.randomUUID()), 201), "$.data.id");
        UUID patient = UUID.randomUUID();
        String admission = JsonPath.read(post200("/api/v1/admissions/admissions", admitJson(patient, ward, bed, null), 201), "$.data.admission.id");
        UUID otherDoctor = UUID.randomUUID();
        String date = LocalDate.now().plusDays(5).toString();
        String edit = """
                {"attendingDoctorId":"%s","departmentId":"%s","admissionType":"ELECTIVE","admissionSource":"EMERGENCY",
                 "provisionalDiagnosis":"Acute appendicitis with localised peritonitis","expectedDischargeDate":"%s","reason":"%s"}""";
        String body = edit.formatted(otherDoctor, newDept, date, "Patient moved under surgery unit");

        // Without the right: refused.
        mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(staff()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        // A reason is required.
        mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(editor()).contentType(MediaType.APPLICATION_JSON)
                .content(edit.formatted(otherDoctor, newDept, date, ""))).andExpect(status().isBadRequest());
        // The expected discharge date cannot be moved into the past.
        mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(editor()).contentType(MediaType.APPLICATION_JSON)
                .content(edit.formatted(otherDoctor, newDept, LocalDate.now().minusDays(1), "Typo"))).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("EXPECTED_DISCHARGE_IN_PAST"));

        String updated = mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(editor()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(updated, "$.data.admission.attendingDoctorId")).isEqualTo(otherDoctor.toString());
        assertThat(JsonPath.<String>read(updated, "$.data.admission.departmentId")).isEqualTo(newDept.toString());
        assertThat(JsonPath.<String>read(updated, "$.data.admission.admissionType")).isEqualTo("ELECTIVE");
        assertThat(JsonPath.<String>read(updated, "$.data.admission.provisionalDiagnosis")).isEqualTo("Acute appendicitis with localised peritonitis");
        List<String> fields = JsonPath.read(updated, "$.data.changes[*].field");
        assertThat(fields).containsExactlyInAnyOrder("ATTENDING_DOCTOR", "DEPARTMENT", "ADMISSION_TYPE", "PROVISIONAL_DIAGNOSIS", "EXPECTED_DISCHARGE_DATE");
        assertThat(JsonPath.<List<String>>read(updated, "$.data.changes[?(@.field == 'DEPARTMENT')].newValue")).containsExactly("General Medicine");
        assertThat(JsonPath.<List<String>>read(updated, "$.data.changes[?(@.field == 'ADMISSION_TYPE')].oldValue")).containsExactly("EMERGENCY");
        assertThat(JsonPath.<List<String>>read(updated, "$.data.changes[*].reason")).allMatch("Patient moved under surgery unit"::equals);
        assertThat(JsonPath.<List<String>>read(updated, "$.data.changes[*].changedByName")).allMatch("ipd"::equals);
        // The same values again: nothing to change.
        mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(editor()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("NO_CHANGES"));

        // The patient timeline shows the correction, with field names only (no clinical text).
        String history = mvc.perform(get("/api/v1/admissions/internal/history/events?patientId=" + patient + "&hospitalId=" + HOSPITAL + "&limit=50")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> summaries = JsonPath.read(history, "$.data.events[?(@.eventType == 'ADMISSION_UPDATED')].summary");
        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0)).startsWith("Admission details changed: ").contains("attending doctor", "provisional diagnosis")
                .doesNotContain("peritonitis");

        // Once discharge has started the details are frozen.
        post200("/api/v1/admissions/admissions/" + admission + "/discharge/initiate",
                "{\"dischargeType\":\"ROUTINE\",\"finalDiagnosis\":\"Appendicitis\",\"dischargeSummary\":\"Recovered\"}", 200);
        mvc.perform(put("/api/v1/admissions/admissions/" + admission).with(editor()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit.formatted(DOCTOR, DEPT, date, "Back to the first doctor")))
                .andExpect(jsonPath("$.code").value("ADMISSION_NOT_EDITABLE"));
    }

    static JwtRequestPostProcessor editor() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", DOCTOR.toString()).claim("username", "ipd"))
                .authorities(Arrays.stream(new String[]{"admission.read", "admission.update"})
                        .map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    /** Used by hospital-service before it permanently deletes a physical bed. */
    @Test
    void bedReferenceCheckCountsWardMappingsAndIsServiceOnly() throws Exception {
        String ward = JsonPath.read(post200("/api/v1/admissions/wards",
                "{\"code\":\"RW-" + System.nanoTime() % 10000 + "\",\"name\":\"Ref Ward\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\",\"bedChargeServiceId\":\"" + BED_TARIFF + "\"}", 201), "$.data.id");
        UUID mapped = UUID.randomUUID();
        post200("/api/v1/admissions/ward-beds", "{\"wardId\":\"%s\",\"bedId\":\"%s\"}".formatted(ward, mapped), 201);

        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("username", "svc-hospital-service"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        mvc.perform(get("/api/v1/admissions/internal/references/beds/" + mapped).with(service)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(1));
        mvc.perform(get("/api/v1/admissions/internal/references/beds/" + UUID.randomUUID()).with(service)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(0));
        // Another hospital's scope does not see this hospital's mappings.
        mvc.perform(get("/api/v1/admissions/internal/references/beds/" + mapped).with(service)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.references").value(0));
        // Ordinary staff tokens cannot call it.
        mvc.perform(get("/api/v1/admissions/internal/references/beds/" + mapped).with(staff()))
                .andExpect(status().isForbidden());
    }
}

package com.tattvamedha.moms.appointment;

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
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Flow D against real PostgreSQL. Patient / doctor / price references are stubbed at the service boundary
 * (ReferenceDataClient); everything else - locking, unique indexes, outbox - is real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AppointmentBookingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DEPARTMENT = UUID.randomUUID();
    static final UUID CONSULT_SERVICE = UUID.randomUUID();

    UUID DOCTOR;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    final java.util.Set<UUID> eligibleDoctors = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @BeforeEach
    void stubs() {
        DOCTOR = UUID.randomUUID();
        when(references.clinician(any(), eq(DOCTOR), any(), anyList()))
                .thenReturn(new ClinicianRef(DOCTOR, TENANT, "Dr. Anil Kumar", "DOCTOR", "ACTIVE", true, true, List.of(DEPARTMENT)));
        // Booking lists only doctors still eligible in administration; by default the test doctor is.
        eligibleDoctors.clear();
        eligibleDoctors.add(DOCTOR);
        when(references.eligibleClinicians(any(), any(), any(), anyList())).thenAnswer(inv -> {
            java.util.Collection<UUID> ids = inv.getArgument(1);
            return ids.stream().filter(eligibleDoctors::contains).collect(java.util.stream.Collectors.toSet());
        });
        when(references.activePatient(any(), any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            return new PatientRef(id, TENANT, HOSPITAL, "UHID-2026-000123", "MRN-2026-000045", "Ravi Teja", "MALE",
                    LocalDate.of(1985, 5, 5), "O_POS", "9876543210", "ACTIVE");
        });
        when(references.price(any(), eq(CONSULT_SERVICE), any(), any()))
                .thenReturn(new PriceRef(CONSULT_SERVICE, "CONS-GEN", "General consultation", "CONSULTATION", DEPARTMENT,
                        "GENERAL", LocalDate.now(), new BigDecimal("500.00"), BigDecimal.ZERO, "999312", true, "BASE"));
    }

    JwtRequestPostProcessor staff(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString())
                        .claim("staffId", DOCTOR.toString())
                        .claim("username", "front-desk"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    private String createTodaySchedule(int capacity) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String body = """
                {"doctorId":"%s","departmentId":"%s","dayOfWeek":"%s","startTime":"00:00:00","endTime":"23:30:00",
                 "slotMinutes":30,"maxPatientsPerSlot":%d,"consultationServiceId":"%s","validFrom":"%s","location":"OPD-1"}"""
                .formatted(DOCTOR, DEPARTMENT, today.getDayOfWeek(), capacity, CONSULT_SERVICE, today.minusDays(1));
        var r = mvc.perform(post("/api/v1/appointments/schedules").with(staff("appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.doctorName").value("Dr. Anil Kumar"))
                .andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    private String bookingJson(String scheduleId, UUID patient, String start) {
        return """
                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"%s","visitType":"NEW",
                 "bookingSource":"WALK_IN","reasonForVisit":"Fever"}"""
                .formatted(patient, scheduleId, LocalDate.now(ZoneId.of("Asia/Kolkata")), start);
    }

    /** Regression: a schedule outlives staff changes, so booking must re-check the doctor's eligibility. */
    @Test
    void doctorWhoIsNoLongerEligibleIsNotOfferedOrBookable() throws Exception {
        String scheduleId = createTodaySchedule(2);
        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        mvc.perform(get("/api/v1/appointments/available-doctors").param("departmentId", DEPARTMENT.toString()).param("date", today)
                        .with(staff("appointment.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[?(@.doctorId=='%s')]".formatted(DOCTOR)).exists());

        eligibleDoctors.remove(DOCTOR);   // e.g. suspended, or moved to another department

        mvc.perform(get("/api/v1/appointments/available-doctors").param("departmentId", DEPARTMENT.toString()).param("date", today)
                        .with(staff("appointment.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[?(@.doctorId=='%s')]".formatted(DOCTOR)).doesNotExist());
        mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, UUID.randomUUID(), "10:30:00")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCTOR_NOT_AVAILABLE"));
    }

    @Test
    void concurrentBookingsNeverOverfillASlot() throws Exception {
        String scheduleId = createTodaySchedule(1);
        var pool = Executors.newFixedThreadPool(8);
        List<Callable<Integer>> attempts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            UUID patient = UUID.randomUUID();
            attempts.add(() -> mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                            .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, patient, "10:00:00")))
                    .andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : pool.invokeAll(attempts)) {
            statuses.add(f.get());
        }
        pool.shutdown();
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(7);
        Integer live = jdbc.queryForObject("select count(*) from appointments where hospital_id=? and start_time='10:00' and status='BOOKED'",
                Integer.class, HOSPITAL);
        assertThat(live).isEqualTo(1);
    }

    @Test
    void bookCheckInQueueCancelLifecycle() throws Exception {
        String scheduleId = createTodaySchedule(2);
        UUID patient = UUID.randomUUID();

        var booked = mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, patient, "11:00:00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("BOOKED"))
                .andExpect(jsonPath("$.data.patientUhid").value("UHID-2026-000123"))
                .andExpect(jsonPath("$.data.consultationFee").value(500.00))
                .andReturn();
        String id = JsonPath.read(booked.getResponse().getContentAsString(), "$.data.id");
        // The clock time is stored exactly as booked, whatever the server's own time zone (an Indian-time server
        // stored 11:00 as 05:30, and SQL-built histories and reports then showed the wrong time).
        assertThat(jdbc.queryForObject("SELECT start_time::text FROM appointments WHERE id = ?::uuid", String.class, id))
                .isEqualTo("11:00:00");

        // Same patient, same time: rejected.
        mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, patient, "11:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ALREADY_BOOKED"));

        // Cannot complete before check-in -> friendly workflow error.
        mvc.perform(post("/api/v1/appointments/appointments/" + id + "/complete").with(staff("appointment.consult")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_WORKFLOW_TRANSITION"));

        mvc.perform(post("/api/v1/appointments/appointments/" + id + "/check-in").with(staff("appointment.checkin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.data.tokenNumber").value(1))
                .andExpect(jsonPath("$.data.chargePosted").value(true));
        // The doctor is told a patient is waiting (MOMS Staff push + inbox), without patient details.
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_STAFF_WORKLIST_ITEM'
                  and jsonb_exists(payload->'metadata'->'staffIds', ?) and payload->>'idempotencyKey' = ?""", Integer.class,
                DOCTOR.toString(), "appointment-checked-in:" + id)).isEqualTo(1);

        mvc.perform(get("/api/v1/appointments/queue").param("doctorId", DOCTOR.toString()).with(staff("appointment.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(id));

        // Consultation charge is queued for billing exactly once, with a deterministic idempotency key.
        Integer charges = jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?",
                Integer.class, "charge:APPOINTMENT:" + id);
        assertThat(charges).isEqualTo(1);

        mvc.perform(post("/api/v1/appointments/appointments/" + id + "/cancel").with(staff("appointment.cancel"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Patient left\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // Charge reversal queued; slot freed and bookable again.
        Integer reversals = jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?",
                Integer.class, "charge-cancel:APPOINTMENT:" + id);
        assertThat(reversals).isEqualTo(1);
        mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, patient, "11:00:00")))
                .andExpect(status().isCreated());
    }

    @Test
    void doctorLeaveBlocksBooking() throws Exception {
        String scheduleId = createTodaySchedule(1);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        mvc.perform(post("/api/v1/appointments/schedule-exceptions").with(staff("appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":\"%s\",\"exceptionDate\":\"%s\",\"fullDay\":false,\"startTime\":\"15:00:00\",\"endTime\":\"16:00:00\",\"exceptionType\":\"LEAVE\"}"
                                .formatted(DOCTOR, today)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(scheduleId, UUID.randomUUID(), "15:30:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCTOR_UNAVAILABLE"));
    }
}

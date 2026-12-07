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
 * MOMS Patient app booking (/api/v1/appointments/me): a patient token books, lists and cancels only for patients
 * linked to the account, through the same booking rules as the front desk. Link lookups (PatientSelfAccess) and the
 * hospital directory are stubbed; scheduling, locking and SQL are real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientAppBookingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_TENANT_HOSPITAL = UUID.randomUUID();
    static final UUID DEPARTMENT = UUID.randomUUID();
    static final UUID CONSULT_SERVICE = UUID.randomUUID();
    static final UUID APP_USER = UUID.randomUUID();

    UUID DOCTOR;
    UUID MY_PATIENT;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    final java.util.Set<UUID> eligibleDoctors = java.util.concurrent.ConcurrentHashMap.newKeySet();
    @MockitoBean com.tattvamedha.moms.common.selfservice.PatientSelfAccess access;
    @MockitoBean com.tattvamedha.moms.common.security.HospitalDirectory hospitals;
    @MockitoBean com.tattvamedha.moms.appointment.online.OnlineBookingClients online;

    @BeforeEach
    void stubs() {
        DOCTOR = UUID.randomUUID();
        MY_PATIENT = UUID.randomUUID();
        when(references.clinician(any(), eq(DOCTOR), any(), anyList()))
                .thenReturn(new ClinicianRef(DOCTOR, TENANT, "Dr. Anil Kumar", "DOCTOR", "ACTIVE", true, true, List.of(DEPARTMENT)));
        // Booking lists only doctors still eligible in administration; by default the test doctor is.
        eligibleDoctors.clear();
        eligibleDoctors.add(DOCTOR);
        when(references.eligibleClinicians(any(), any(), any(), anyList())).thenAnswer(inv -> {
            java.util.Collection<UUID> ids = inv.getArgument(1);
            return ids.stream().filter(eligibleDoctors::contains).collect(java.util.stream.Collectors.toSet());
        });
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-2026-000777", "MRN-1", "Lakshmi Devi", "FEMALE", LocalDate.of(1990, 4, 12), "O_POS", "9876500011", "ACTIVE"));
        when(references.price(any(), eq(CONSULT_SERVICE), any(), any()))
                .thenReturn(new PriceRef(CONSULT_SERVICE, "CONS-GEN", "General consultation", "CONSULTATION", DEPARTMENT,
                        "GENERAL", LocalDate.now(), new BigDecimal("500.00"), BigDecimal.ZERO, "999312", true, "BASE"));
        when(hospitals.tenantOf(HOSPITAL)).thenReturn(java.util.Optional.of(TENANT));
        when(hospitals.tenantOf(OTHER_TENANT_HOSPITAL)).thenReturn(java.util.Optional.of(UUID.randomUUID()));
        var link = new com.tattvamedha.moms.common.selfservice.PatientSelfAccess.Link(MY_PATIENT, TENANT);
        when(access.currentUser()).thenReturn(APP_USER);
        when(access.links()).thenReturn(List.of(link));
        when(access.require(MY_PATIENT)).thenReturn(link);
        when(access.require(org.mockito.ArgumentMatchers.argThat(id -> id != null && !id.equals(MY_PATIENT))))
                .thenThrow(new com.tattvamedha.moms.common.exception.ResourceNotFoundException("PATIENT_NOT_FOUND", "not linked"));
        when(access.select(any())).thenReturn(List.of(link));
        // Online booking switched on for the hospital (public discovery settings, hospital-service).
        when(online.bookingSettings(any(), any())).thenReturn(java.util.Map.of("onlineBooking", true, "onlinePayment", false, "paymentRequired", false));
    }

    JwtRequestPostProcessor staff(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString()).claim("hospitalId", HOSPITAL.toString())
                        .claim("staffId", DOCTOR.toString()).claim("username", "front-desk"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    /** A patient app token: no organisation or hospital in the sign-in, only the self-service permissions. */
    JwtRequestPostProcessor app() {
        return jwt().jwt(j -> j.subject(APP_USER.toString()))
                .authorities(new SimpleGrantedAuthority("patient.self.read"), new SimpleGrantedAuthority("patient.self.book"));
    }

    private String createTodaySchedule() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String body = """
                {"doctorId":"%s","departmentId":"%s","dayOfWeek":"%s","startTime":"00:00:00","endTime":"23:30:00",
                 "slotMinutes":30,"maxPatientsPerSlot":1,"consultationServiceId":"%s","validFrom":"%s","location":"OPD-1"}"""
                .formatted(DOCTOR, DEPARTMENT, today.getDayOfWeek(), CONSULT_SERVICE, today.minusDays(1));
        var r = mvc.perform(post("/api/v1/appointments/schedules").with(staff("appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    private String booking(UUID patient, UUID hospital, String scheduleId, String start) {
        return """
                {"patientId":"%s","hospitalId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"%s","reasonForVisit":"Fever"}"""
                .formatted(patient, hospital, scheduleId, LocalDate.now(ZoneId.of("Asia/Kolkata")), start);
    }

    @Test
    void patientBooksSeesAndCancelsOwnAppointment() throws Exception {
        String scheduleId = createTodaySchedule();

        mvc.perform(get("/api/v1/appointments/me/doctors").param("hospitalId", HOSPITAL.toString()).with(app()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/appointments/me/availability").param("hospitalId", HOSPITAL.toString())
                        .param("doctorId", DOCTOR.toString()).param("date", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString()).with(app()))
                .andExpect(status().isOk());

        var booked = mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(MY_PATIENT, HOSPITAL, scheduleId, "23:00:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_BOOKED"))
                .andExpect(jsonPath("$.data.status").value("BOOKED"))
                .andReturn();
        String id = JsonPath.read(booked.getResponse().getContentAsString(), "$.data.id");
        assertThat(jdbc.queryForObject("select booking_source from appointments where id = ?::uuid", String.class, id))
                .isEqualTo("PATIENT_PORTAL");

        // The same slot rules as the front desk: the slot (capacity 1) is now full.
        mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"23:00:00","visitType":"NEW",
                                 "bookingSource":"WALK_IN"}""".formatted(UUID.randomUUID(), scheduleId, LocalDate.now(ZoneId.of("Asia/Kolkata")))))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/v1/appointments/me").param("upcoming", "true").with(app()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].doctorName").value("Dr. Anil Kumar"))
                .andExpect(jsonPath("$.data.content[0].appointmentNumber").exists());
        mvc.perform(get("/api/v1/appointments/me").with(app())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mvc.perform(post("/api/v1/appointments/me/" + id + "/cancel").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Feeling better\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        // Local QA 5 Dec 2026: the patient (and the family account) must be told, and the reminders withdrawn.
        var cancelled = jdbc.queryForList("select payload->>'type' as type, payload->'metadata'->>'patientId' as patient, "
                + "payload->'commonVariables'->>'doctorName' as doctor, payload->'commonVariables'->>'patientName' as name, "
                + "payload->'commonVariables'->>'reason' as reason "
                + "from outbox_events where aggregate_id = ?::uuid and event_type = 'NOTIFICATION_APPOINTMENT_CANCELLED'", id);
        assertThat(cancelled).hasSize(1);
        assertThat(cancelled.get(0).get("patient")).isEqualTo(MY_PATIENT.toString());
        // The in-app message names the patient and the doctor (a family account can tell whose appointment it was).
        assertThat(cancelled.get(0).get("doctor")).isEqualTo("Dr. Anil Kumar");
        assertThat(cancelled.get(0).get("name")).isNotNull();
        // The SMS/email templates show the reason; without it notification-service refused the message.
        assertThat(cancelled.get(0).get("reason")).isEqualTo("Feeling better");
    }

    @Test
    void patientCannotActForOthersOrOtherOrganisations() throws Exception {
        String scheduleId = createTodaySchedule();
        // Not linked to this account.
        mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(UUID.randomUUID(), HOSPITAL, scheduleId, "22:00:00")))
                .andExpect(status().isNotFound());
        // Linked, but the record is with another organisation's hospital.
        mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(MY_PATIENT, OTHER_TENANT_HOSPITAL, scheduleId, "22:00:00")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PATIENT_NOT_REGISTERED_HERE"));

        // Someone else's appointment: invisible and cannot be cancelled.
        var other = mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"21:00:00","visitType":"NEW",
                                 "bookingSource":"WALK_IN"}""".formatted(UUID.randomUUID(), scheduleId, LocalDate.now(ZoneId.of("Asia/Kolkata")))))
                .andExpect(status().isCreated()).andReturn();
        String otherId = JsonPath.read(other.getResponse().getContentAsString(), "$.data.id");
        mvc.perform(post("/api/v1/appointments/me/" + otherId + "/cancel").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select status from appointments where id = ?::uuid", String.class, otherId)).isEqualTo("BOOKED");

        // A staff token cannot use the patient endpoints, and a patient token cannot use staff booking.
        mvc.perform(get("/api/v1/appointments/me").with(staff("appointment.book"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/appointments/appointments").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}")).andExpect(status().is4xxClientError());
    }
}

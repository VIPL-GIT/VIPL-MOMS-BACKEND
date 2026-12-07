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
 * Online booking from the public discovery flow: the hospital's online-booking switch is enforced on the server,
 * online payment holds the slot (PENDING_PAYMENT) until billing reports the payment, holds expire and free the slot,
 * paid cancellations are refunded, patients reschedule their own bookings, and a doctor cannot be double-booked across
 * two facilities of the organisation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class OnlineBookingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.booking.payment-job-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();
    static final UUID DEPARTMENT = UUID.randomUUID();
    static final UUID CONSULT_SERVICE = UUID.randomUUID();
    static final UUID APP_USER = UUID.randomUUID();
    static final LocalDate DAY = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);

    UUID DOCTOR;
    UUID MY_PATIENT;
    final java.util.Map<String, Object> settings = new java.util.concurrent.ConcurrentHashMap<>();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.tattvamedha.moms.appointment.online.OnlinePaymentJob job;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean com.tattvamedha.moms.common.selfservice.PatientSelfAccess access;
    @MockitoBean com.tattvamedha.moms.common.security.HospitalDirectory hospitals;
    @MockitoBean com.tattvamedha.moms.appointment.online.OnlineBookingClients online;

    @BeforeEach
    void stubs() {
        DOCTOR = UUID.randomUUID();
        MY_PATIENT = UUID.randomUUID();
        when(references.clinician(any(), eq(DOCTOR), any(), anyList()))
                .thenReturn(new ClinicianRef(DOCTOR, TENANT, "Dr. Online Test", "DOCTOR", "ACTIVE", true, true, List.of(DEPARTMENT)));
        when(references.eligibleClinicians(any(), any(), any(), anyList())).thenAnswer(inv -> new java.util.HashSet<UUID>(inv.getArgument(1)));
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-2026-000888", "MRN-8", "Online Patient", "FEMALE", LocalDate.of(1990, 4, 12), "O_POS", "9000000099", "ACTIVE"));
        when(references.price(any(), eq(CONSULT_SERVICE), any(), any()))
                .thenReturn(new PriceRef(CONSULT_SERVICE, "CONS-GEN", "General consultation", "CONSULTATION", DEPARTMENT,
                        "GENERAL", LocalDate.now(), new BigDecimal("500.00"), new BigDecimal("18"), "999312", true, "BASE"));
        when(hospitals.tenantOf(HOSPITAL)).thenReturn(java.util.Optional.of(TENANT));
        when(hospitals.tenantOf(HOSPITAL_B)).thenReturn(java.util.Optional.of(TENANT));
        var link = new com.tattvamedha.moms.common.selfservice.PatientSelfAccess.Link(MY_PATIENT, TENANT);
        when(access.currentUser()).thenReturn(APP_USER);
        when(access.links()).thenReturn(List.of(link));
        when(access.require(MY_PATIENT)).thenReturn(link);
        when(access.select(any())).thenReturn(List.of(link));
        settings.clear();
        settings.putAll(java.util.Map.of("onlineBooking", true, "onlinePayment", true, "paymentRequired", false));
        when(online.bookingSettings(any(), any())).thenAnswer(inv -> java.util.Map.copyOf(settings));
    }

    JwtRequestPostProcessor staff(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString()).claim("hospitalId", hospital.toString()).claim("username", "front-desk"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor app() {
        return jwt().jwt(j -> j.subject(APP_USER.toString()))
                .authorities(new SimpleGrantedAuthority("patient.self.read"), new SimpleGrantedAuthority("patient.self.book"));
    }

    private String schedule(UUID hospital) throws Exception {
        String body = """
                {"doctorId":"%s","departmentId":"%s","dayOfWeek":"%s","startTime":"09:00:00","endTime":"12:00:00",
                 "slotMinutes":30,"maxPatientsPerSlot":1,"consultationServiceId":"%s","validFrom":"%s","location":"OPD-1"}"""
                .formatted(DOCTOR, DEPARTMENT, DAY.getDayOfWeek(), CONSULT_SERVICE, DAY.minusDays(1));
        var r = mvc.perform(post("/api/v1/appointments/schedules").with(staff(hospital, "appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    private String booking(String scheduleId, String start, Boolean payOnline) {
        return """
                {"patientId":"%s","hospitalId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"%s","payOnline":%s}"""
                .formatted(MY_PATIENT, HOSPITAL, scheduleId, DAY, start, payOnline);
    }

    private String book(String scheduleId, String start, Boolean payOnline, String expectedStatus) throws Exception {
        var r = mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(scheduleId, start, payOnline)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(expectedStatus)).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    private int confirmations(String id) {
        return jdbc.queryForObject("select count(*) from outbox_events where aggregate_id = ?::uuid and event_type = 'NOTIFICATION_APPOINTMENT_CONFIRMED'",
                Integer.class, id);
    }

    @Test
    void onlineBookingSwitchIsEnforcedByTheServer() throws Exception {
        String scheduleId = schedule(HOSPITAL);
        settings.put("onlineBooking", false);
        mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(scheduleId, "09:00:00", false)))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("ONLINE_BOOKING_OFF"));
        settings.put("onlineBooking", true);
        settings.put("onlinePayment", false);
        mvc.perform(post("/api/v1/appointments/me/book").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content(booking(scheduleId, "09:00:00", true)))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("ONLINE_PAYMENT_OFF"));
        // Pay at hospital: booked straight away.
        String id = book(scheduleId, "09:00:00", false, "BOOKED");
        assertThat(jdbc.queryForObject("select payment_status from appointments where id = ?::uuid", String.class, id)).isEqualTo("PAY_AT_HOSPITAL");
        assertThat(confirmations(id)).isEqualTo(1);
    }

    @Test
    void paymentHoldConfirmExpireAndRefund() throws Exception {
        String scheduleId = schedule(HOSPITAL);
        String held = book(scheduleId, "09:30:00", true, "PENDING_PAYMENT");
        assertThat(confirmations(held)).isZero();
        // The held slot is not offered to anyone else.
        mvc.perform(post("/api/v1/appointments/appointments").with(staff(HOSPITAL, "appointment.book")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"09:30:00","visitType":"NEW","bookingSource":"FRONT_DESK"}"""
                                .formatted(UUID.randomUUID(), scheduleId, DAY)))
                .andExpect(status().isConflict());

        UUID intent = UUID.randomUUID();
        when(online.createIntent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Map.of("intentId", intent.toString(), "status", "CREATED", "amount", "590.00"));
        mvc.perform(post("/api/v1/appointments/me/" + held + "/payment").with(app())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intentId").value(intent.toString()));
        // Amount includes tax (500 + 18%).
        org.mockito.Mockito.verify(online).createIntent(eq(TENANT), eq(HOSPITAL), eq(UUID.fromString(held)), eq(MY_PATIENT), eq(APP_USER),
                eq(new BigDecimal("590.00")), any(), any());

        // Not paid yet: cannot confirm.
        when(online.intent(any(), any(), eq(intent))).thenReturn(java.util.Map.of("status", "FAILED"));
        mvc.perform(post("/api/v1/appointments/me/" + held + "/payment/confirm").with(app()))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("PAYMENT_NOT_COMPLETED"));
        // Paid: confirmed once, even if confirmed twice.
        when(online.intent(any(), any(), eq(intent))).thenReturn(java.util.Map.of("status", "SUCCEEDED", "reference", "MOCK-PAY-1"));
        mvc.perform(post("/api/v1/appointments/me/" + held + "/payment/confirm").with(app())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("BOOKED")).andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        mvc.perform(post("/api/v1/appointments/me/" + held + "/payment/confirm").with(app())).andExpect(status().isOk());
        assertThat(confirmations(held)).isEqualTo(1);

        // Cancelling a paid booking owes a refund, which the job records once billing confirms it.
        mvc.perform(post("/api/v1/appointments/me/" + held + "/cancel").with(app()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Plans changed\"}")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select payment_status from appointments where id = ?::uuid", String.class, held)).isEqualTo("REFUND_PENDING");
        when(online.refund(any(), any(), eq(intent), any())).thenReturn(java.util.Map.of("status", "REFUNDED", "refundReference", "MOCK-REF-1"));
        job.runOnce();
        assertThat(jdbc.queryForObject("select payment_status from appointments where id = ?::uuid", String.class, held)).isEqualTo("REFUNDED");

        // A hold that runs out is released and the slot can be booked again.
        String expiring = book(scheduleId, "10:00:00", true, "PENDING_PAYMENT");
        jdbc.update("update appointments set hold_expires_at = now() - interval '1 minute' where id = ?::uuid", expiring);
        job.runOnce();
        assertThat(jdbc.queryForObject("select status from appointments where id = ?::uuid", String.class, expiring)).isEqualTo("CANCELLED");
        book(scheduleId, "10:00:00", false, "BOOKED");

        // Payment that completes after the hold was released is refunded, not confirmed.
        String late = book(scheduleId, "10:30:00", true, "PENDING_PAYMENT");
        UUID lateIntent = UUID.randomUUID();
        when(online.createIntent(any(), any(), eq(UUID.fromString(late)), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Map.of("intentId", lateIntent.toString(), "status", "CREATED"));
        mvc.perform(post("/api/v1/appointments/me/" + late + "/payment").with(app())).andExpect(status().isOk());
        jdbc.update("update appointments set status='CANCELLED', cancellation_reason='expired', hold_expires_at=null where id = ?::uuid", late);
        when(online.intent(any(), any(), eq(lateIntent))).thenReturn(java.util.Map.of("status", "SUCCEEDED", "reference", "MOCK-PAY-2"));
        mvc.perform(post("/api/v1/appointments/me/" + late + "/payment/confirm").with(app()))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("PAYMENT_TOO_LATE"));
        org.mockito.Mockito.verify(online).refund(any(), any(), eq(lateIntent), any());
    }

    @Test
    void doctorCannotBeBookedAtTwoFacilitiesAtOnceAndPatientsReschedule() throws Exception {
        String atA = schedule(HOSPITAL);
        String atB = schedule(HOSPITAL_B);
        String id = book(atA, "11:00:00", false, "BOOKED");
        mvc.perform(post("/api/v1/appointments/appointments").with(staff(HOSPITAL_B, "appointment.book")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"11:00:00","visitType":"NEW","bookingSource":"FRONT_DESK"}"""
                                .formatted(UUID.randomUUID(), atB, DAY)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DOCTOR_BOOKED_ELSEWHERE"));

        // The patient moves the booking to 11:30; the old slot is free again.
        var moved = mvc.perform(post("/api/v1/appointments/me/" + id + "/reschedule").with(app()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scheduleId\":\"%s\",\"appointmentDate\":\"%s\",\"startTime\":\"11:30:00\"}".formatted(atA, DAY)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("BOOKED")).andReturn();
        String newId = JsonPath.read(moved.getResponse().getContentAsString(), "$.data.id");
        assertThat(jdbc.queryForObject("select status from appointments where id = ?::uuid", String.class, id)).isEqualTo("RESCHEDULED");
        assertThat(jdbc.queryForObject("select payment_status from appointments where id = ?::uuid", String.class, newId)).isEqualTo("PAY_AT_HOSPITAL");
        book(atA, "11:00:00", false, "BOOKED");
    }
}

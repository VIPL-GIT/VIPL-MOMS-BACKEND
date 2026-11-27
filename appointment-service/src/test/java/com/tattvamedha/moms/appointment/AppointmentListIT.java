package com.tattvamedha.moms.appointment;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Appointment list on large tables (Phase 6): ordering, search and the capped total (CappedPaging). */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AppointmentListIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID SMALL = UUID.randomUUID();
    static final UUID BIG = UUID.randomUUID();
    static final String A = "/api/v1/appointments/appointments";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor staff(UUID hospital) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()))
                .authorities(new SimpleGrantedAuthority("appointment.read"));
    }

    private void seed(UUID hospital, int days, int perDay, String prefix) {
        UUID schedule = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO doctor_schedules (id, tenant_id, hospital_id, doctor_id, doctor_name, department_id, day_of_week,
                    start_time, end_time, slot_minutes, max_patients_per_slot, valid_from, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'Dr. Anitha', ?, 'MONDAY', '09:00', '17:00', 5, 1, date '2025-01-01', 'ACTIVE', now(), now())""",
                schedule, TENANT, hospital, UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("""
                INSERT INTO appointments (id, tenant_id, hospital_id, appointment_number, patient_id, patient_name, patient_mrn,
                    doctor_id, doctor_name, department_id, schedule_id, appointment_date, start_time, end_time, slot_sequence,
                    visit_type, booking_source, status, created_at, updated_at)
                SELECT gen_random_uuid(), s.tenant_id, s.hospital_id, ? || d || '-' || n, gen_random_uuid(), 'Patient ' || n,
                       'MRN' || d || n, s.doctor_id, s.doctor_name, s.department_id, s.id, date '2026-01-01' + d,
                       time '09:00' + n * interval '1 minute', time '09:00' + (n + 1) * interval '1 minute', 1,
                       'NEW', 'WALK_IN', 'COMPLETED', now(), now()
                FROM doctor_schedules s, generate_series(0, ? - 1) d, generate_series(0, ? - 1) n WHERE s.id = ?""",
                prefix, days, perDay, schedule);
    }

    @BeforeAll
    void seedAll() {
        seed(SMALL, 3, 4, "AS");       // 12 appointments over 3 days
        seed(BIG, 201, 50, "AB");      // 10,050 appointments
    }

    @Test
    void dayViewRunsInClinicOrderAndHistoryIsNewestFirst() throws Exception {
        mvc.perform(get(A).param("date", "2026-01-02").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.totalCapped").value(false))
                .andExpect(jsonPath("$.data.content[0].startTime").value("09:00:00"))
                .andExpect(jsonPath("$.data.content[3].startTime").value("09:03:00"));
        mvc.perform(get(A).with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(12))
                .andExpect(jsonPath("$.data.content[0].appointmentDate").value("2026-01-03"))
                .andExpect(jsonPath("$.data.content[0].startTime").value("09:03:00"));
    }

    @Test
    void exactTotalsOnShortListsAndPastTheEnd() throws Exception {
        mvc.perform(get(A).param("size", "5").param("page", "2").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(12))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.last").value(true));
        mvc.perform(get(A).param("size", "5").param("page", "9").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(12))
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    void searchUsesTheTrigramIndexes() throws Exception {
        mvc.perform(get(A).param("q", "as1-2").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].appointmentNumber").value("AS1-2"));
        // The other hospital's appointments are never visible.
        mvc.perform(get(A).param("q", "ab").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void veryLargeHistoryReportsACappedTotal() throws Exception {
        mvc.perform(get(A).param("size", "100").with(staff(BIG))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(10000))
                .andExpect(jsonPath("$.data.totalCapped").value(true))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.content[0].appointmentDate").value("2026-07-20"));
    }

    /** A corrected patient name or mobile reaches every copy on the patient's appointments, in all hospitals. */
    @Test
    void patientDetailCorrectionsRefreshAppointmentCopies() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        for (UUID hospital : new UUID[] {SMALL, BIG}) {
            jdbc.update("""
                    INSERT INTO appointments (id, tenant_id, hospital_id, appointment_number, patient_id, patient_name, patient_uhid,
                        patient_mobile, doctor_id, doctor_name, department_id, schedule_id, appointment_date, start_time, end_time,
                        slot_sequence, visit_type, booking_source, status, created_at, updated_at)
                    SELECT gen_random_uuid(), tenant_id, ?, 'PD-' || substr(?::text, 1, 8), ?, 'Old Name', 'UHID-PD-1', '9000000001',
                        doctor_id, doctor_name, department_id, id, date '2026-03-02', '10:00', '10:05', 1, 'NEW', 'FRONT_DESK',
                        'BOOKED', now(), now()
                    FROM doctor_schedules WHERE tenant_id = ? LIMIT 1""", hospital, hospital, patient, TENANT);
        }
        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        org.springframework.test.web.servlet.request.RequestPostProcessor internal = req -> {
            req.addHeader("X-Tenant-Id", TENANT.toString());
            req.addHeader("X-Hospital-Id", SMALL.toString());
            return service.postProcessRequest(req);
        };
        String body = "{\"patientId\":\"%s\",\"fullName\":\"Corrected Name\",\"uhid\":\"UHID-PD-1\",\"mobile\":\"\"}";

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/appointments/internal/patient-details")
                        .with(internal).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body.formatted(patient)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(2));
        // Redelivery changes nothing; another patient's appointments are untouched.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/appointments/internal/patient-details")
                        .with(internal).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body.formatted(patient)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(0));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/appointments/internal/patient-details")
                        .with(internal).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body.formatted(other)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(0));

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForList(
                "select patient_name || '|' || coalesce(patient_mobile, '-') from appointments where patient_id = ?", String.class, patient))
                .containsOnly("Corrected Name|-");
        mvc.perform(get(A).param("q", "Corrected").param("date", "2026-03-02").with(staff(SMALL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].patientName").value("Corrected Name"));
        // Only internal services may call it.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/appointments/internal/patient-details")
                        .with(staff(SMALL)).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body.formatted(patient)))
                .andExpect(status().isForbidden());
    }
}

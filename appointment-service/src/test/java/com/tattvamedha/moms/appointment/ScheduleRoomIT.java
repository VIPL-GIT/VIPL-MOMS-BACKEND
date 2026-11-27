package com.tattvamedha.moms.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.appointment.service.impl.ScheduleServiceImpl.RoomRef;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 18: doctor schedules use real consultation rooms of the hospital; the server refuses rooms of another
 * hospital, rooms that are not consultation rooms, and a second doctor in an exclusive room at the same time (also
 * under concurrent requests). Appointments carry the session's location, and a reschedule takes the new one.
 * The facility register (hospital-service) is stubbed at the HTTP client; PostgreSQL, locks and checks are real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ScheduleRoomIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID CARDIOLOGY = UUID.randomUUID();
    static final UUID ORTHO = UUID.randomUUID();
    UUID ROOM_203;      // exclusive consultation room, Cardiology
    UUID ROOM_204;      // exclusive consultation room, any department
    UUID SHARED_HALL;   // OPD hall for two doctors
    UUID XRAY_ROOM;     // radiology room: not for consultations
    static final UUID OTHER_HOSPITAL_ROOM = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean InternalServiceClient client;

    final Map<UUID, RoomRef> rooms = new ConcurrentHashMap<>();
    UUID doctorA;
    UUID doctorB;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void stubs() {
        doctorA = UUID.randomUUID();
        doctorB = UUID.randomUUID();
        // Fresh rooms per test: schedules from other tests stay in the database.
        ROOM_203 = UUID.randomUUID();
        ROOM_204 = UUID.randomUUID();
        SHARED_HALL = UUID.randomUUID();
        XRAY_ROOM = UUID.randomUUID();
        for (UUID d : List.of(doctorA, doctorB)) {
            when(references.clinician(any(), eq(d), any(), anyList())).thenReturn(new ClinicianRef(d, TENANT,
                    d.equals(doctorA) ? "Dr. Asha Rao" : "Dr. Bala Menon", "DOCTOR", "ACTIVE", true, true, List.of(CARDIOLOGY, ORTHO)));
        }
        when(references.eligibleClinicians(any(), any(), any(), anyList())).thenAnswer(inv -> new java.util.HashSet<>((java.util.Collection<UUID>) inv.getArgument(1)));
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL, "UHID-T-1",
                "MRN-T-1", "Test Patient", "FEMALE", LocalDate.of(1990, 1, 1), "O_POS", "9000000001", "ACTIVE"));
        rooms.put(ROOM_203, room(ROOM_203, "203", "Cardiology OPD 1", "CONSULTATION", CARDIOLOGY, 1, null));
        rooms.put(ROOM_204, room(ROOM_204, "204", null, "OTHER", null, 1, "OPD"));
        rooms.put(SHARED_HALL, room(SHARED_HALL, "G-01", "OPD hall", "CONSULTATION", null, 2, null));
        rooms.put(XRAY_ROOM, room(XRAY_ROOM, "R-1", "X-ray 1", "RADIOLOGY", null, 1, null));
        when(client.getOptional(eq("hospital-service"), anyString(), any(), any(), any())).thenAnswer(inv -> {
            String path = inv.getArgument(1);
            if (!path.startsWith("/api/v1/internal/hospitals/" + HOSPITAL + "/rooms/")) {
                return Optional.empty();
            }
            return Optional.ofNullable(rooms.get(UUID.fromString(path.substring(path.lastIndexOf('/') + 1))));
        });
    }

    static RoomRef room(UUID id, String number, String name, String type, UUID department, int max, String serviceType) {
        String label = "Main Campus › Block A › Second Floor › Room " + number + (name == null ? "" : " · " + name);
        return new RoomRef(id, number, name, type, "AVAILABLE", department, max, max > 1, serviceType == null ? null : "OPD counter",
                serviceType, label, true);
    }

    JwtRequestPostProcessor staff(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("username", "hospital-admin"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    String scheduleJson(UUID doctor, UUID department, UUID room, String start, String end) {
        return """
                {"doctorId":"%s","departmentId":"%s","dayOfWeek":"%s","startTime":"%s","endTime":"%s","slotMinutes":30,
                 "maxPatientsPerSlot":1,"validFrom":"%s","roomId":%s}"""
                .formatted(doctor, department, today().getDayOfWeek(), start, end, today().minusDays(1),
                        room == null ? "null" : "\"" + room + "\"");
    }

    org.springframework.test.web.servlet.ResultActions create(UUID doctor, UUID department, UUID room, String start, String end) throws Exception {
        return mvc.perform(post("/api/v1/appointments/schedules").with(staff("appointment.schedule.manage"))
                .contentType(MediaType.APPLICATION_JSON).content(scheduleJson(doctor, department, room, start, end)));
    }

    String id(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void scheduleTakesARealConsultationRoomAndRefusesUnsuitableOnes() throws Exception {
        create(doctorA, CARDIOLOGY, ROOM_203, "09:00:00", "12:00:00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.roomId").value(ROOM_203.toString()))
                .andExpect(jsonPath("$.data.locationLabel").value("Main Campus › Block A › Second Floor › Room 203 · Cardiology OPD 1"));
        // A room mapped to an OPD service location also counts as a consultation room.
        create(doctorB, ORTHO, ROOM_204, "09:00:00", "12:00:00").andExpect(status().isCreated());

        create(doctorB, ORTHO, OTHER_HOSPITAL_ROOM, "14:00:00", "15:00:00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_IN_HOSPITAL"));
        create(doctorB, ORTHO, XRAY_ROOM, "14:00:00", "15:00:00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOR_CONSULTATION"));
        create(doctorB, ORTHO, ROOM_203, "14:00:00", "15:00:00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOM_OTHER_DEPARTMENT"));
        RoomRef maintenance = new RoomRef(ROOM_204, "204", null, "CONSULTATION", "MAINTENANCE", null, 1, false, null, null, "Room 204", true);
        rooms.put(ROOM_204, maintenance);
        create(doctorA, CARDIOLOGY, ROOM_204, "14:00:00", "15:00:00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOM_UNAVAILABLE"));
    }

    @Test
    void anExclusiveRoomCannotHoldTwoDoctorsAtOnceButASharedRoomCan() throws Exception {
        String a = id(create(doctorA, CARDIOLOGY, ROOM_203, "09:00:00", "12:00:00").andExpect(status().isCreated()));

        create(doctorB, CARDIOLOGY, ROOM_203, "11:00:00", "13:00:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROOM_ALREADY_ASSIGNED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already assigned during the selected time")));
        // Back to back is fine.
        create(doctorB, CARDIOLOGY, ROOM_203, "12:00:00", "13:00:00").andExpect(status().isCreated());

        // Editing revalidates: moving doctor B's other session into A's hours is refused.
        String b2 = id(create(doctorB, CARDIOLOGY, ROOM_203, "15:00:00", "16:00:00").andExpect(status().isCreated()));
        mvc.perform(put("/api/v1/appointments/schedules/" + b2).with(staff("appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(scheduleJson(doctorB, CARDIOLOGY, ROOM_203, "10:00:00", "11:00:00")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_ALREADY_ASSIGNED"));

        // Deactivating A's session releases the room; re-activating it is refused while B holds the room.
        mvc.perform(patch("/api/v1/appointments/schedules/" + a + "/status").with(staff("appointment.schedule.manage"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}")).andExpect(status().isOk());
        String b3 = id(create(doctorB, CARDIOLOGY, ROOM_203, "09:00:00", "10:00:00").andExpect(status().isCreated()));
        mvc.perform(patch("/api/v1/appointments/schedules/" + a + "/status").with(staff("appointment.schedule.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_ALREADY_ASSIGNED"));
        assertThat(b3).isNotBlank();

        // A shared OPD hall takes two doctors at the same time, not three.
        UUID doctorC = UUID.randomUUID();
        when(references.clinician(any(), eq(doctorC), any(), anyList())).thenReturn(new ClinicianRef(doctorC, TENANT, "Dr. Chitra",
                "DOCTOR", "ACTIVE", true, true, List.of(CARDIOLOGY)));
        create(doctorA, CARDIOLOGY, SHARED_HALL, "17:00:00", "18:00:00").andExpect(status().isCreated());
        create(doctorB, CARDIOLOGY, SHARED_HALL, "17:00:00", "18:00:00").andExpect(status().isCreated());
        create(doctorC, CARDIOLOGY, SHARED_HALL, "17:00:00", "18:00:00").andExpect(status().isConflict());
    }

    @Test
    void concurrentRequestsForTheSameRoomAndTimeGiveOneSchedule() throws Exception {
        UUID[] doctors = new UUID[6];
        for (int i = 0; i < doctors.length; i++) {
            UUID d = UUID.randomUUID();
            doctors[i] = d;
            when(references.clinician(any(), eq(d), any(), anyList())).thenReturn(new ClinicianRef(d, TENANT, "Dr. " + i, "DOCTOR",
                    "ACTIVE", true, true, List.of(CARDIOLOGY)));
        }
        var pool = Executors.newFixedThreadPool(doctors.length);
        try {
            List<Callable<Integer>> calls = Arrays.stream(doctors).<Callable<Integer>>map(d -> () ->
                    create(d, CARDIOLOGY, ROOM_203, "19:00:00", "20:00:00").andReturn().getResponse().getStatus()).toList();
            List<Integer> codes = pool.invokeAll(calls).stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
            assertThat(codes.stream().filter(c -> c == 201).count()).isEqualTo(1);
            assertThat(codes.stream().filter(c -> c == 409).count()).isEqualTo(doctors.length - 1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void appointmentsShowTheSessionRoomAndARescheduleTakesTheNewRoom() throws Exception {
        String morning = id(create(doctorA, CARDIOLOGY, ROOM_203, "00:00:00", "11:30:00").andExpect(status().isCreated()));
        String evening = id(create(doctorA, CARDIOLOGY, SHARED_HALL, "12:00:00", "23:30:00").andExpect(status().isCreated()));

        String booked = JsonPath.read(mvc.perform(post("/api/v1/appointments/appointments").with(staff("appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"patientId":"%s","scheduleId":"%s","appointmentDate":"%s","startTime":"11:00:00","visitType":"NEW",
                                 "bookingSource":"FRONT_DESK","reasonForVisit":"Chest pain review"}""".formatted(UUID.randomUUID(), morning,
                                today().plusDays(7))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.roomId").value(ROOM_203.toString()))
                .andExpect(jsonPath("$.data.locationLabel").value(org.hamcrest.Matchers.containsString("Room 203")))
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        mvc.perform(get("/api/v1/appointments/availability").param("doctorId", doctorA.toString())
                        .param("date", today().plusDays(7).toString()).with(staff("appointment.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.scheduleId=='%s')].location".formatted(evening)).value(org.hamcrest.Matchers.hasItem(
                        org.hamcrest.Matchers.containsString("OPD hall"))));

        mvc.perform(post("/api/v1/appointments/appointments/" + booked + "/reschedule").with(staff("appointment.reschedule"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"scheduleId":"%s","appointmentDate":"%s","startTime":"18:00:00","reason":"Patient prefers evening"}"""
                                .formatted(evening, today().plusDays(7))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(SHARED_HALL.toString()))
                .andExpect(jsonPath("$.data.locationLabel").value(org.hamcrest.Matchers.containsString("OPD hall")));
    }
}

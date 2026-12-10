package com.tattvamedha.moms.telemedicine;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.telemedicine.client.AppointmentClient;
import com.tattvamedha.moms.telemedicine.client.AppointmentClient.AppointmentView;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
 * The Phase 1 flow end to end against real PostgreSQL: network set-up, opening a teleconsultation for an appointment,
 * the doctor and the patient (MOMS Patient app) joining, ending it and the organisation dashboard. appointment-service,
 * the patient-app links and the hospital directory are stubbed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class TeleconsultationFlowIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.telemedicine.jitsi.base-url", () -> "https://meet.example.gov.in");
        r.add("moms.telemedicine.jitsi.app-secret", () -> "integration-test-secret-at-least-32-bytes!!");
    }

    final UUID tenant = UUID.randomUUID();
    final UUID medicalCollege = UUID.randomUUID();
    final UUID phc = UUID.randomUUID();
    final UUID doctor = UUID.randomUUID();
    final UUID patient = UUID.randomUUID();
    final UUID appUser = UUID.randomUUID();
    final UUID teleAppointment = UUID.randomUUID();
    final UUID opdAppointment = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean AppointmentClient appointments;
    @MockitoBean PatientSelfAccess access;
    @MockitoBean HospitalDirectory hospitals;

    @BeforeEach
    void stubs() {
        LocalDateTime soon = LocalDateTime.now(ZoneId.of("Asia/Kolkata")).plusMinutes(5).withSecond(0).withNano(0);
        when(appointments.get(eq(tenant), eq(medicalCollege), eq(teleAppointment))).thenReturn(appointment(teleAppointment, "TELECONSULTATION", soon));
        when(appointments.get(eq(tenant), eq(medicalCollege), eq(opdAppointment))).thenReturn(appointment(opdAppointment, "NEW", soon));
        when(hospitals.tenantOf(medicalCollege)).thenReturn(Optional.of(tenant));
        when(hospitals.tenantOf(phc)).thenReturn(Optional.of(tenant));
        var link = new PatientSelfAccess.Link(patient, tenant);
        when(access.require(patient)).thenReturn(link);
        when(access.require(org.mockito.ArgumentMatchers.argThat(id -> id != null && !id.equals(patient))))
                .thenThrow(new ResourceNotFoundException("PATIENT_NOT_FOUND", "not linked"));
        when(access.select(any())).thenReturn(List.of(link));
        when(access.links()).thenReturn(List.of(link));
    }

    AppointmentView appointment(UUID id, String visitType, LocalDateTime at) {
        return new AppointmentView(id, tenant, medicalCollege, "APT-" + id.toString().substring(0, 6), patient, "Lakshmi Devi",
                "UHID-1", "9876543210", doctor, "Asha Rao", UUID.randomUUID(), at.toLocalDate(), at.toLocalTime(),
                at.toLocalTime().plusMinutes(15), visitType, "BOOKED");
    }

    JwtRequestPostProcessor staff(UUID staffId, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", tenant.toString()).claim("hospitalId", medicalCollege.toString())
                        .claim("staffId", staffId.toString()).claim("username", "staff"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor orgAdmin(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString()).claim("username", "state-admin"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor app() {
        return jwt().jwt(j -> j.subject(appUser.toString())).authorities(new SimpleGrantedAuthority("patient.self.read"));
    }

    @Test
    void networkSessionJoinEndAndDashboard() throws Exception {
        // 1. The state places a Medical College (hub) and a PHC under it.
        mvc.perform(put("/api/v1/telemedicine/network/facilities/" + medicalCollege).with(orgAdmin("tenant.configuration.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalName\":\"Govt Medical College\",\"facilityLevel\":\"MEDICAL_COLLEGE\",\"district\":\"Mysuru\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hub").value(true));
        mvc.perform(put("/api/v1/telemedicine/network/facilities/" + phc).with(orgAdmin("tenant.configuration.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalName\":\"PHC Hunsur\",\"facilityLevel\":\"PHC\",\"parentHospitalId\":\"" + medicalCollege + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.parentHospitalName").value("Govt Medical College"));
        // A Medical College cannot escalate to a PHC.
        mvc.perform(put("/api/v1/telemedicine/network/facilities/" + medicalCollege).with(orgAdmin("tenant.configuration.manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalName\":\"Govt Medical College\",\"facilityLevel\":\"MEDICAL_COLLEGE\",\"parentHospitalId\":\"" + phc + "\"}"))
                .andExpect(jsonPath("$.code").value("PARENT_NOT_A_HUB"));
        mvc.perform(get("/api/v1/telemedicine/network").with(orgAdmin("hospital.read")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].spokes").value(1));

        // 2. Front desk opens the teleconsultation; opening twice gives the same session.
        String opened = mvc.perform(post("/api/v1/telemedicine/sessions").with(staff(UUID.randomUUID(), "appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"appointmentId\":\"" + teleAppointment + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SCHEDULED"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(opened, "$.data.id");
        mvc.perform(post("/api/v1/telemedicine/sessions").with(staff(UUID.randomUUID(), "appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"appointmentId\":\"" + teleAppointment + "\"}"))
                .andExpect(jsonPath("$.data.id").value(id));
        // An ordinary OPD appointment is not a teleconsultation.
        mvc.perform(post("/api/v1/telemedicine/sessions").with(staff(UUID.randomUUID(), "appointment.book"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"appointmentId\":\"" + opdAppointment + "\"}"))
                .andExpect(jsonPath("$.code").value("NOT_A_TELECONSULTATION"));

        // 3. Only the assigned doctor conducts it; a health worker needs consent first.
        mvc.perform(post("/api/v1/telemedicine/sessions/" + id + "/join").with(staff(UUID.randomUUID(), "appointment.consult")))
                .andExpect(jsonPath("$.code").value("NOT_TREATING_DOCTOR"));
        mvc.perform(post("/api/v1/telemedicine/sessions/" + id + "/join").with(staff(UUID.randomUUID(), "appointment.checkin"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ASSISTANT\"}"))
                .andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));
        mvc.perform(post("/api/v1/telemedicine/sessions/" + id + "/join").with(staff(doctor, "appointment.consult")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.moderator").value(true))
                .andExpect(jsonPath("$.data.url").value(containsString("https://meet.example.gov.in/moms")))
                .andExpect(jsonPath("$.data.displayName").value("Dr. Asha Rao"));
        mvc.perform(get("/api/v1/telemedicine/sessions/" + id).with(staff(doctor, "appointment.read")))
                .andExpect(jsonPath("$.data.status").value("WAITING"));

        // 4. The patient joins from the app (implied consent): the consultation goes live.
        mvc.perform(get("/api/v1/telemedicine/me/sessions").with(app()))
                .andExpect(jsonPath("$.data[0].doctorInRoom").value(true))
                .andExpect(jsonPath("$.data[0].canJoinNow").value(true));
        mvc.perform(post("/api/v1/telemedicine/me/appointments/" + teleAppointment + "/join").param("hospitalId", medicalCollege.toString()).with(app()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.moderator").value(false))
                .andExpect(jsonPath("$.data.displayName").value("Lakshmi Devi"));
        mvc.perform(get("/api/v1/telemedicine/sessions/" + id).with(staff(doctor, "appointment.read")))
                .andExpect(jsonPath("$.data.status").value("LIVE"))
                .andExpect(jsonPath("$.data.consentMode").value("PATIENT_INITIATED"));

        // Someone else's appointment is invisible to the app account.
        when(appointments.get(eq(tenant), eq(medicalCollege), any())).thenAnswer(i -> {
            AppointmentView a = appointment(i.getArgument(2), "TELECONSULTATION", LocalDateTime.now(ZoneId.of("Asia/Kolkata")));
            return new AppointmentView(a.id(), tenant, medicalCollege, "APT-X", UUID.randomUUID(), "Other", null, null, doctor,
                    "Asha Rao", null, a.appointmentDate(), a.startTime(), a.endTime(), "TELECONSULTATION", "BOOKED");
        });
        mvc.perform(post("/api/v1/telemedicine/me/appointments/" + UUID.randomUUID() + "/join").param("hospitalId", medicalCollege.toString()).with(app()))
                .andExpect(status().isNotFound());

        // 5. The doctor ends it; the activity log tells the story.
        mvc.perform(post("/api/v1/telemedicine/sessions/" + id + "/end").with(staff(doctor, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Advised review in 2 weeks\"}"))
                .andExpect(jsonPath("$.data.status").value("ENDED"));
        mvc.perform(get("/api/v1/telemedicine/sessions/" + id + "/events").with(staff(doctor, "appointment.read")))
                .andExpect(jsonPath("$.data[*].eventType").value(hasItems("OPENED", "JOINED", "CONSENT_RECORDED", "ENDED")));
        mvc.perform(post("/api/v1/telemedicine/sessions/" + id + "/join").with(staff(doctor, "appointment.consult")))
                .andExpect(jsonPath("$.code").value("TELE_SESSION_CLOSED"));

        // 6. The state dashboard counts it.
        String today = java.time.LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        mvc.perform(get("/api/v1/telemedicine/dashboard").param("from", today).param("to", today).with(orgAdmin("hospital.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.completed").value(1))
                .andExpect(jsonPath("$.data.facilities[0].hospitalName").value("Govt Medical College"));

        // 7. AAM service package can be tagged after the call; the completed call is on the patient's timeline.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/telemedicine/sessions/" + id + "/service-package")
                        .with(staff(doctor, "appointment.consult")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"servicePackage\":\"NON_COMMUNICABLE_DISEASES\"}"))
                .andExpect(jsonPath("$.data.servicePackage").value("NON_COMMUNICABLE_DISEASES"));
        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        mvc.perform(get("/api/v1/telemedicine/internal/history/events?patientId=" + patient + "&hospitalId=" + medicalCollege + "&patientAudience=true")
                        .with(service).header("X-Tenant-Id", tenant.toString()).header("X-Hospital-Id", medicalCollege.toString()))
                .andExpect(jsonPath("$.data.events[0].eventType").value("TELECONSULTATION_COMPLETED"))
                .andExpect(jsonPath("$.data.events[0].summary").value(containsString("Asha Rao")));
        mvc.perform(get("/api/v1/telemedicine/dashboard").param("from", today).param("to", today).with(orgAdmin("hospital.read")))
                .andExpect(jsonPath("$.data.servicePackages[0].teleconsultations").value(1));
    }
}

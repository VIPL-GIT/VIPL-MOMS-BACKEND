package com.tattvamedha.moms.telemedicine;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.telemedicine.service.ReferralEscalationJob;
import java.time.LocalDate;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 2 end to end against real PostgreSQL: a PHC refers to its District Hospital, the DH specialist accepts and
 * both sides join the video room, advice comes back and the PHC closes it; a second referral is declined; a third
 * is escalated by hand and a fourth by the overdue job, up to the Medical College.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class SpokeToHubReferralFlowIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.telemedicine.jitsi.base-url", () -> "https://meet.example.gov.in");
        r.add("moms.telemedicine.jitsi.app-secret", () -> "integration-test-secret-at-least-32-bytes!!");
        r.add("moms.telemedicine.referral.job-interval", () -> "PT1H");
    }

    static final String BASE = "/api/v1/telemedicine";

    final UUID tenant = UUID.randomUUID();
    final UUID college = UUID.randomUUID();
    final UUID district = UUID.randomUUID();
    final UUID phc = UUID.randomUUID();
    final UUID physician = UUID.randomUUID();   // DH, General Medicine
    final UUID otherDoctor = UUID.randomUUID();  // DH, not assigned
    final UUID medicalOfficer = UUID.randomUUID(); // PHC
    final UUID patient = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReferralEscalationJob job;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean HospitalDirectory hospitals;

    @BeforeEach
    void stubs() {
        for (UUID h : List.of(college, district, phc)) {
            when(hospitals.tenantOf(h)).thenReturn(Optional.of(tenant));
        }
        when(references.activePatient(any(), eq(patient))).thenReturn(new PatientRef(patient, tenant, phc, "UHID-77", "MRN-1",
                "Ramesh Gowda", "MALE", LocalDate.of(1970, 3, 1), "B+", "9876500000", "ACTIVE"));
        when(references.clinician(any(), any(), any(), any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            String name = id.equals(physician) ? "Dr. Kavya (Physician)" : "Dr. Other";
            return new ClinicianRef(id, tenant, name, "DOCTOR", "ACTIVE", true, true, List.of());
        });
    }

    JwtRequestPostProcessor at(UUID hospital, UUID staffId, String... authorities) {
        return jwt().jwt(j -> {
                    j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                            .claim("hospitalId", hospital.toString()).claim("username", "staff");
                    if (staffId != null) {
                        j.claim("staffId", staffId.toString());
                    }
                })
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString()).claim("username", "admin"))
                .authorities(new SimpleGrantedAuthority("tenant.configuration.manage"), new SimpleGrantedAuthority("hospital.read"));
    }

    void facility(UUID id, String name, String level, UUID parent) throws Exception {
        mvc.perform(put(BASE + "/network/facilities/" + id).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalName\":\"" + name + "\",\"facilityLevel\":\"" + level + "\""
                                + (parent == null ? "" : ",\"parentHospitalId\":\"" + parent + "\"") + "}"))
                .andExpect(status().isOk());
    }

    String refer(String priority, String mode) throws Exception {
        String body = "{\"patientId\":\"" + patient + "\",\"toHospitalId\":\"" + district + "\",\"specialty\":\"GENERAL_MEDICINE\","
                + "\"priority\":\"" + priority + "\",\"mode\":\"" + mode + "\",\"consentMode\":\"VERBAL\","
                + "\"chiefComplaint\":\"Chest pain for 2 hours\",\"vitals\":\"BP 150/90, SpO2 96%\",\"question\":\"Thrombolyse here or transfer?\"}";
        String out = mvc.perform(post(BASE + "/referrals").with(at(phc, medicalOfficer, "treatment.encounter.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.side").value("SPOKE"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(out, "$.data.id");
    }

    @Test
    void referAcceptJoinAdviseCloseDeclineEscalate() throws Exception {
        // Network: Medical College ← District Hospital ← PHC.
        facility(college, "Govt Medical College", "MEDICAL_COLLEGE", null);
        facility(district, "District Hospital Mandya", "DISTRICT_HOSPITAL", college);
        facility(phc, "PHC Keragodu", "PHC", district);

        // DH roster: the physician is on duty every day, all day.
        mvc.perform(post(BASE + "/roster").with(at(district, null, "appointment.schedule.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specialty\":\"GENERAL_MEDICINE\",\"doctorId\":\"" + physician + "\",\"startTime\":\"00:00\",\"endTime\":\"23:59:59\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.doctorName").value("Dr. Kavya (Physician)"))
                .andExpect(jsonPath("$.data.onDutyNow").value(true));
        mvc.perform(post(BASE + "/roster").with(at(district, null, "appointment.read")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specialty\":\"GENERAL_MEDICINE\",\"doctorId\":\"" + physician + "\",\"startTime\":\"09:00\",\"endTime\":\"17:00\"}"))
                .andExpect(status().isForbidden());

        // The PHC sees both hubs, nearest first, with who is on duty.
        mvc.perform(get(BASE + "/referrals/hubs?specialty=GENERAL_MEDICINE").with(at(phc, medicalOfficer, "appointment.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].hospitalId").value(district.toString()))
                .andExpect(jsonPath("$.data[0].onDutyNow[0].doctorName").value("Dr. Kavya (Physician)"))
                .andExpect(jsonPath("$.data[1].hospitalId").value(college.toString()));

        // A PHC cannot refer to a hospital outside its chain, nor without proper consent.
        mvc.perform(post(BASE + "/referrals").with(at(phc, medicalOfficer, "treatment.encounter.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patient + "\",\"toHospitalId\":\"" + UUID.randomUUID() + "\",\"specialty\":\"GENERAL_MEDICINE\","
                                + "\"priority\":\"URGENT\",\"mode\":\"LIVE\",\"consentMode\":\"VERBAL\",\"chiefComplaint\":\"x\"}"))
                .andExpect(jsonPath("$.code").value("HUB_NOT_REACHABLE"));
        mvc.perform(post(BASE + "/referrals").with(at(phc, medicalOfficer, "treatment.encounter.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patient + "\",\"toHospitalId\":\"" + district + "\",\"specialty\":\"GENERAL_MEDICINE\","
                                + "\"priority\":\"URGENT\",\"mode\":\"LIVE\",\"consentMode\":\"PATIENT_INITIATED\",\"chiefComplaint\":\"x\"}"))
                .andExpect(jsonPath("$.code").value("CONSENT_MODE_NOT_ALLOWED"));

        // ---- 1. LIVE emergency referral: accept, both join, advise, close.
        String live = refer("EMERGENCY", "LIVE");
        mvc.perform(get(BASE + "/referrals?box=INCOMING").with(at(district, physician, "appointment.read")))
                .andExpect(jsonPath("$.data.content[0].id").value(live))
                .andExpect(jsonPath("$.data.content[0].side").value("HUB"));
        // The Medical College does not see it.
        mvc.perform(get(BASE + "/referrals/" + live).with(at(college, null, "appointment.read"))).andExpect(status().isNotFound());
        // Spoke cannot join before acceptance; spoke cannot accept.
        mvc.perform(post(BASE + "/referrals/" + live + "/join").with(at(phc, medicalOfficer, "treatment.encounter.manage")))
                .andExpect(jsonPath("$.code").value("REFERRAL_ROOM_NOT_OPEN"));
        mvc.perform(post(BASE + "/referrals/" + live + "/accept").with(at(phc, medicalOfficer, "appointment.consult")))
                .andExpect(jsonPath("$.code").value("WRONG_SIDE"));

        mvc.perform(post(BASE + "/referrals/" + live + "/accept").with(at(district, physician, "appointment.consult")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.assignedDoctorName").value("Dr. Kavya (Physician)"))
                .andExpect(jsonPath("$.data.sessionId").isNotEmpty());
        mvc.perform(post(BASE + "/referrals/" + live + "/accept").with(at(district, otherDoctor, "appointment.consult")))
                .andExpect(jsonPath("$.code").value("REFERRAL_NOT_WAITING"));
        // Another DH doctor cannot enter as the specialist.
        mvc.perform(post(BASE + "/referrals/" + live + "/join").with(at(district, otherDoctor, "appointment.consult")))
                .andExpect(jsonPath("$.code").value("NOT_ASSIGNED_SPECIALIST"));
        mvc.perform(post(BASE + "/referrals/" + live + "/join").with(at(district, physician, "appointment.consult")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.moderator").value(true));
        mvc.perform(post(BASE + "/referrals/" + live + "/join").with(at(phc, medicalOfficer, "treatment.encounter.manage")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.moderator").value(false));

        mvc.perform(post(BASE + "/referrals/" + live + "/advice").with(at(district, physician, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assessment\":\"Likely ACS\",\"advice\":\"Aspirin 300 mg, ECG, transfer\",\"transferRecommended\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ADVISED"))
                .andExpect(jsonPath("$.data.transferRecommended").value(true));
        String sessionId = JsonPath.read(mvc.perform(get(BASE + "/referrals/" + live).with(at(phc, null, "appointment.read")))
                .andReturn().getResponse().getContentAsString(), "$.data.sessionId");
        assertThat(jdbc.queryForObject("SELECT status FROM tele_sessions WHERE id = ?::uuid", String.class, sessionId)).isEqualTo("ENDED");
        mvc.perform(post(BASE + "/referrals/" + live + "/close").with(at(phc, medicalOfficer, "treatment.encounter.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Shifted by 108 ambulance\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(get(BASE + "/referrals/" + live + "/events").with(at(phc, null, "appointment.read")))
                .andExpect(jsonPath("$.data[0].eventType").value("REQUESTED"))
                .andExpect(jsonPath("$.data[-1].eventType").value("CLOSED"));

        // ---- 2. ASYNC routine referral answered in writing straight away; a second one declined.
        String written = refer("ROUTINE", "ASYNC");
        mvc.perform(post(BASE + "/referrals/" + written + "/advice").with(at(district, physician, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"advice\":\"Continue metformin, HbA1c in 3 months\"}"))
                .andExpect(jsonPath("$.data.status").value("ADVISED"))
                .andExpect(jsonPath("$.data.assignedDoctorName").value("Dr. Kavya (Physician)"));
        String declined = refer("ROUTINE", "ASYNC");
        mvc.perform(post(BASE + "/referrals/" + declined + "/decline").with(at(district, physician, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Needs a dermatologist\"}"))
                .andExpect(jsonPath("$.data.status").value("DECLINED"));

        // ---- 3. Escalated by hand from the DH to the Medical College; the MC has nowhere higher.
        String manual = refer("URGENT", "LIVE");
        mvc.perform(post(BASE + "/referrals/" + manual + "/escalate").with(at(district, physician, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"No cardiologist here\"}"))
                .andExpect(jsonPath("$.data.toHospitalId").value(college.toString()))
                .andExpect(jsonPath("$.data.escalationCount").value(1));
        mvc.perform(get(BASE + "/referrals/" + manual).with(at(district, physician, "appointment.read"))).andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/referrals/" + manual + "/escalate").with(at(college, null, "appointment.consult"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"none\"}"))
                .andExpect(jsonPath("$.code").value("NO_HIGHER_HUB"));
        mvc.perform(post(BASE + "/referrals/" + manual + "/cancel").with(at(phc, medicalOfficer, "treatment.encounter.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Patient left against advice\"}"))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // ---- 4. Overdue: the job moves it up once, then flags it at the top.
        String overdue = refer("EMERGENCY", "ASYNC");
        jdbc.update("UPDATE tele_referrals SET due_at = now() - interval '1 minute' WHERE id = ?::uuid", overdue);
        mvc.perform(get(BASE + "/referrals?box=INCOMING&overdue=true").with(at(district, physician, "appointment.read")))
                .andExpect(jsonPath("$.data.content[0].id").value(overdue))
                .andExpect(jsonPath("$.data.content[0].overdue").value(true));
        assertThat(job.runOnce()).isGreaterThanOrEqualTo(1);
        mvc.perform(get(BASE + "/referrals/" + overdue).with(at(phc, null, "appointment.read")))
                .andExpect(jsonPath("$.data.toHospitalId").value(college.toString()))
                .andExpect(jsonPath("$.data.overdue").value(false));
        jdbc.update("UPDATE tele_referrals SET due_at = now() - interval '1 minute' WHERE id = ?::uuid", overdue);
        job.runOnce();
        assertThat(jdbc.queryForObject("SELECT overdue_notified FROM tele_referrals WHERE id = ?::uuid", Boolean.class, overdue)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tele_referral_events WHERE referral_id = ?::uuid AND event_type = 'OVERDUE'",
                Integer.class, overdue)).isEqualTo(1);
        job.runOnce();   // flagged only once
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tele_referral_events WHERE referral_id = ?::uuid AND event_type = 'OVERDUE'",
                Integer.class, overdue)).isEqualTo(1);

        // ---- Dashboard: referral figures per hub.
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        mvc.perform(get(BASE + "/dashboard").param("from", today.minusDays(1).toString()).param("to", today.plusDays(1).toString()).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.referrals[?(@.hospitalId == '" + district + "')].advised").value(org.hamcrest.Matchers.hasItem(2)))
                .andExpect(jsonPath("$.data.referrals[?(@.hospitalId == '" + district + "')].declined").value(org.hamcrest.Matchers.hasItem(1)));
    }
}

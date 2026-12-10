package com.tattvamedha.moms.telemedicine;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.files.FileReferenceClient.FileRef;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.telemedicine.client.TeleFileClient;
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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 4 (store-and-forward) against real PostgreSQL: the PHC attaches an ECG and an X-ray to a written referral,
 * the District Hospital specialist opens and reviews them, asks for more, the PHC answers; files follow the referral
 * when it is escalated, and only the PHC and the hub holding it can open them. The central file store is stubbed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class StoreAndForwardIT {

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
    static final byte[] PDF = "%PDF-1.4 test ecg".getBytes();

    final UUID tenant = UUID.randomUUID();
    final UUID college = UUID.randomUUID();
    final UUID district = UUID.randomUUID();
    final UUID phc = UUID.randomUUID();
    final UUID specialist = UUID.randomUUID();
    final UUID mo = UUID.randomUUID();
    final UUID patient = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean HospitalDirectory hospitals;
    @MockitoBean FileReferenceClient files;
    @MockitoBean TeleFileClient fileContent;

    @BeforeEach
    void stubs() {
        for (UUID h : List.of(college, district, phc)) {
            when(hospitals.tenantOf(h)).thenReturn(Optional.of(tenant));
        }
        when(references.activePatient(any(), eq(patient))).thenReturn(new PatientRef(patient, tenant, phc, "UHID-5", null,
                "Manjunath", "MALE", LocalDate.of(1960, 1, 1), null, null, "ACTIVE"));
        when(references.clinician(any(), any(), any(), any())).thenAnswer(inv ->
                new ClinicianRef(inv.getArgument(1), tenant, "Dr. Rao (Cardiology)", "DOCTOR", "ACTIVE", true, true, List.of()));
        when(files.attach(any(), any(), eq("TELE_ATTACHMENT"), any(), eq(patient))).thenAnswer(inv -> {
            UUID fileId = inv.getArgument(1);
            return new FileRef(fileId, "TELE_ATTACHMENT", inv.getArgument(3), "ecg-" + fileId.toString().substring(0, 4) + ".pdf",
                    "application/pdf", 2048, "sha", null, null, "ATTACHED");
        });
        when(fileContent.content(eq(tenant), any(), any(), any())).thenReturn(PDF);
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

    JwtRequestPostProcessor phcMo() {
        return at(phc, mo, "treatment.encounter.manage", "appointment.read");
    }

    JwtRequestPostProcessor dhSpecialist() {
        return at(district, specialist, "appointment.consult", "appointment.read");
    }

    String refer() throws Exception {
        String out = mvc.perform(post(BASE + "/referrals").with(phcMo()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patient + "\",\"toHospitalId\":\"" + district + "\",\"specialty\":\"CARDIOLOGY\","
                                + "\"priority\":\"ROUTINE\",\"mode\":\"ASYNC\",\"consentMode\":\"WRITTEN\",\"chiefComplaint\":\"Palpitations\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(out, "$.data.id");
    }

    String attach(String referral, JwtRequestPostProcessor who, UUID fileId, String kind) throws Exception {
        String out = mvc.perform(post(BASE + "/referrals/" + referral + "/attachments").with(who).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileId\":\"" + fileId + "\",\"kind\":\"" + kind + "\",\"description\":\"12-lead, 25 mm/s\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(out, "$.data.id");
    }

    @Test
    void attachReviewAskAnswerEscalateAndAccess() throws Exception {
        mvc.perform(put(BASE + "/network/facilities/" + college).with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hospitalName\":\"Medical College\",\"facilityLevel\":\"MEDICAL_COLLEGE\"}")).andExpect(status().isOk());
        mvc.perform(put(BASE + "/network/facilities/" + district).with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hospitalName\":\"District Hospital\",\"facilityLevel\":\"DISTRICT_HOSPITAL\",\"parentHospitalId\":\"" + college + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(put(BASE + "/network/facilities/" + phc).with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hospitalName\":\"PHC\",\"facilityLevel\":\"PHC\",\"parentHospitalId\":\"" + district + "\"}"))
                .andExpect(status().isOk());

        String id = refer();
        UUID ecgFile = UUID.randomUUID();
        String ecg = attach(id, phcMo(), ecgFile, "ECG");
        mvc.perform(post(BASE + "/referrals/" + id + "/attachments").with(phcMo()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileId\":\"" + ecgFile + "\",\"kind\":\"ECG\"}"))
                .andExpect(jsonPath("$.code").value("FILE_ALREADY_ATTACHED"));
        mvc.perform(get(BASE + "/referrals/" + id).with(dhSpecialist()))
                .andExpect(jsonPath("$.data.attachmentCount").value(1)).andExpect(jsonPath("$.data.unreviewedCount").value(1));

        // The hub opens it (no-store, inline); the Medical College cannot (not holding the referral).
        mvc.perform(get(BASE + "/referrals/" + id + "/attachments").with(dhSpecialist()))
                .andExpect(jsonPath("$.data[0].kind").value("ECG")).andExpect(jsonPath("$.data[0].side").value("SPOKE"))
                .andExpect(jsonPath("$.data[0].description").value("12-lead, 25 mm/s"));
        mvc.perform(get(BASE + "/referrals/" + id + "/attachments/" + ecg + "/content").with(dhSpecialist()))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf")).andExpect(content().bytes(PDF))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")));
        mvc.perform(get(BASE + "/referrals/" + id + "/attachments/" + ecg + "/content").with(at(college, null, "appointment.read")))
                .andExpect(status().isNotFound());

        // Review takes the written referral; the finding is recorded.
        mvc.perform(post(BASE + "/referrals/" + id + "/attachments/" + ecg + "/review").with(dhSpecialist())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"finding\":\"Sinus rhythm, frequent VPCs\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.reviewedByName").isNotEmpty())
                .andExpect(jsonPath("$.data.finding").value("Sinus rhythm, frequent VPCs"));
        mvc.perform(get(BASE + "/referrals/" + id).with(dhSpecialist()))
                .andExpect(jsonPath("$.data.status").value("ACCEPTED")).andExpect(jsonPath("$.data.unreviewedCount").value(0));
        // A reviewed file stays; the hub cannot remove the spoke's file.
        mvc.perform(delete(BASE + "/referrals/" + id + "/attachments/" + ecg).with(phcMo())).andExpect(jsonPath("$.code").value("FILE_REVIEWED"));
        mvc.perform(delete(BASE + "/referrals/" + id + "/attachments/" + ecg).with(at(district, specialist, "appointment.consult")))
                .andExpect(jsonPath("$.code").value("NOT_YOUR_FILE"));

        // The specialist asks for more; the PHC adds an X-ray (removes a wrong one) and answers.
        mvc.perform(post(BASE + "/referrals/" + id + "/info-reply").with(phcMo()).contentType(MediaType.APPLICATION_JSON).content("{\"reply\":\"x\"}"))
                .andExpect(jsonPath("$.code").value("NO_OPEN_QUESTION"));
        mvc.perform(post(BASE + "/referrals/" + id + "/request-info").with(dhSpecialist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Please send a chest X-ray and serum potassium\"}"))
                .andExpect(jsonPath("$.data.infoRequest").value("Please send a chest X-ray and serum potassium"));
        UUID wrongFile = UUID.randomUUID();
        String wrong = attach(id, phcMo(), wrongFile, "OTHER");
        mvc.perform(delete(BASE + "/referrals/" + id + "/attachments/" + wrong).with(phcMo())).andExpect(status().isOk());
        verify(files).retire(any(), eq(wrongFile), eq(UUID.fromString(id)));
        attach(id, phcMo(), UUID.randomUUID(), "XRAY");
        mvc.perform(post(BASE + "/referrals/" + id + "/info-reply").with(phcMo()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reply\":\"X-ray attached; potassium 3.1\"}"))
                .andExpect(jsonPath("$.data.infoProvidedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.attachmentCount").value(2))
                .andExpect(jsonPath("$.data.unreviewedCount").value(1));
        mvc.perform(get(BASE + "/referrals/" + id + "/events").with(phcMo()))
                .andExpect(jsonPath("$.data[*].eventType").value(org.hamcrest.Matchers.hasItems("FILE_ADDED", "FILE_REVIEWED",
                        "INFO_REQUESTED", "FILE_REMOVED", "INFO_PROVIDED")));

        // After advice, nothing more can be attached.
        mvc.perform(post(BASE + "/referrals/" + id + "/advice").with(dhSpecialist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"advice\":\"Correct potassium; start metoprolol 25 mg\"}"))
                .andExpect(jsonPath("$.data.status").value("ADVISED"));
        mvc.perform(post(BASE + "/referrals/" + id + "/attachments").with(phcMo()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileId\":\"" + UUID.randomUUID() + "\",\"kind\":\"ECG\"}"))
                .andExpect(jsonPath("$.code").value("REFERRAL_CLOSED"));

        // Files follow an escalated referral: the Medical College can open them, the District Hospital no longer can.
        String moved = refer();
        String file = attach(moved, phcMo(), UUID.randomUUID(), "CLINICAL_PHOTO");
        mvc.perform(post(BASE + "/referrals/" + moved + "/escalate").with(dhSpecialist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Needs cardiologist\"}")).andExpect(status().isOk());
        mvc.perform(get(BASE + "/referrals/" + moved + "/attachments/" + file + "/content").with(at(college, null, "appointment.read")))
                .andExpect(status().isOk());
        mvc.perform(get(BASE + "/referrals/" + moved + "/attachments/" + file + "/content").with(dhSpecialist()))
                .andExpect(status().isNotFound());
    }
}

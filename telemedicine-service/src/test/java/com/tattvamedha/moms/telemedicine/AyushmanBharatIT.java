package com.tattvamedha.moms.telemedicine;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import java.time.LocalDate;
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
 * Phase 3 (Ayushman Bharat) against real PostgreSQL: AAM and PM-JAY flags on the network, AAM service packages and
 * PM-JAY status on a referral, transfer options with empanelment, the timeline that feeds ABDM care contexts and the
 * patient's history, and the AAM figures on the dashboard.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AyushmanBharatIT {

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
    final UUID aam = UUID.randomUUID();
    final UUID specialist = UUID.randomUUID();
    final UUID cho = UUID.randomUUID();
    final UUID patient = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean HospitalDirectory hospitals;

    @BeforeEach
    void stubs() {
        for (UUID h : List.of(college, district, aam)) {
            when(hospitals.tenantOf(h)).thenReturn(Optional.of(tenant));
        }
        when(references.activePatient(any(), eq(patient))).thenReturn(new PatientRef(patient, tenant, aam, "UHID-9", null,
                "Savitha", "FEMALE", LocalDate.of(1995, 6, 1), null, "9000000000", "ACTIVE"));
        when(references.clinician(any(), any(), any(), any())).thenAnswer(inv ->
                new ClinicianRef(inv.getArgument(1), tenant, "Dr. Meera (ObG)", "DOCTOR", "ACTIVE", true, true, List.of()));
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

    void facility(UUID id, String json) throws Exception {
        mvc.perform(put(BASE + "/network/facilities/" + id).with(admin()).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }

    @Test
    void aamPackagesPmjayTransferTimelineAndDashboard() throws Exception {
        facility(college, "{\"hospitalName\":\"Govt Medical College\",\"facilityLevel\":\"MEDICAL_COLLEGE\",\"pmjayEmpanelled\":true}");
        facility(district, "{\"hospitalName\":\"District Hospital\",\"facilityLevel\":\"DISTRICT_HOSPITAL\",\"parentHospitalId\":\"" + college + "\"}");
        facility(aam, "{\"hospitalName\":\"AAM Hosahalli\",\"facilityLevel\":\"AAM_SHC\",\"aamDesignated\":true,\"parentHospitalId\":\"" + district + "\"}");
        mvc.perform(get(BASE + "/network").with(admin()))
                .andExpect(jsonPath("$.data[?(@.hospitalId == '" + college + "')].pmjayEmpanelled").value(hasItem(true)))
                .andExpect(jsonPath("$.data[?(@.hospitalId == '" + aam + "')].aamDesignated").value(hasItem(true)));

        String body = "{\"patientId\":\"" + patient + "\",\"toHospitalId\":\"" + district + "\",\"specialty\":\"OBSTETRICS_GYNAECOLOGY\","
                + "\"priority\":\"URGENT\",\"mode\":\"ASYNC\",\"consentMode\":\"VERBAL\",\"chiefComplaint\":\"High BP at 34 weeks\","
                + "\"servicePackage\":\"PREGNANCY_CHILDBIRTH\",\"pmjayStatus\":\"BENEFICIARY\"";
        // A beneficiary needs the PM-JAY ID.
        mvc.perform(post(BASE + "/referrals").with(at(aam, cho, "treatment.encounter.manage")).contentType(MediaType.APPLICATION_JSON).content(body + "}"))
                .andExpect(jsonPath("$.code").value("PMJAY_ID_REQUIRED"));
        String created = mvc.perform(post(BASE + "/referrals").with(at(aam, cho, "treatment.encounter.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content(body + ",\"pmjayBeneficiaryId\":\"pmj-12345\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.servicePackage").value("PREGNANCY_CHILDBIRTH"))
                .andExpect(jsonPath("$.data.pmjayStatus").value("BENEFICIARY"))
                .andExpect(jsonPath("$.data.pmjayBeneficiaryId").value("PMJ-12345"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");

        // Advice recommends transfer; the options show where PM-JAY is cashless.
        mvc.perform(post(BASE + "/referrals/" + id + "/advice").with(at(district, specialist, "appointment.consult")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"advice\":\"Start labetalol; transfer for delivery\",\"transferRecommended\":true}"))
                .andExpect(jsonPath("$.data.status").value("ADVISED"));
        mvc.perform(get(BASE + "/referrals/" + id + "/transfer-options").with(at(aam, cho, "appointment.read")))
                .andExpect(jsonPath("$.data[0].hospitalId").value(district.toString()))
                .andExpect(jsonPath("$.data[0].currentHub").value(true))
                .andExpect(jsonPath("$.data[0].pmjayEmpanelled").value(false))
                .andExpect(jsonPath("$.data[1].hospitalId").value(college.toString()))
                .andExpect(jsonPath("$.data[1].pmjayEmpanelled").value(true));
        // The hub's Arogya Mitra can correct the status; another hospital cannot see the referral.
        mvc.perform(post(BASE + "/referrals/" + id + "/pmjay").with(at(district, null, "billing.payer.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"NOT_BENEFICIARY\"}"))
                .andExpect(jsonPath("$.data.pmjayStatus").value("NOT_BENEFICIARY"))
                .andExpect(jsonPath("$.data.pmjayBeneficiaryId").doesNotExist());
        mvc.perform(post(BASE + "/referrals/" + id + "/pmjay").with(at(college, null, "billing.payer.manage")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"NOT_BENEFICIARY\"}"))
                .andExpect(status().isNotFound());

        // Timeline (patient history and ABDM care contexts): request and advice, under the AAM where the patient is.
        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
        mvc.perform(get(BASE + "/internal/history/events?patientId=" + patient + "&hospitalId=" + aam + "&patientAudience=true&categories=REFERRAL")
                        .with(service).header("X-Tenant-Id", tenant.toString()).header("X-Hospital-Id", aam.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.events.length()").value(2))
                .andExpect(jsonPath("$.data.events[0].eventType").value("TELE_REFERRAL_ADVISED"))
                .andExpect(jsonPath("$.data.events[0].hospitalId").value(aam.toString()))
                .andExpect(jsonPath("$.data.events[1].eventType").value("TELE_REFERRAL_REQUESTED"));
        // Staff tokens cannot call it.
        mvc.perform(get(BASE + "/internal/history/events?patientId=" + patient + "&hospitalId=" + aam).with(at(aam, cho, "appointment.read")))
                .andExpect(status().isForbidden());

        // Dashboard: the AAM's referral and the package.
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        mvc.perform(get(BASE + "/dashboard").param("from", today.minusDays(1).toString()).param("to", today.plusDays(1).toString()).with(admin()))
                .andExpect(jsonPath("$.data.facilities[?(@.hospitalId == '" + aam + "')].aamDesignated").value(hasItem(true)))
                .andExpect(jsonPath("$.data.facilities[?(@.hospitalId == '" + aam + "')].referralsSent").value(hasItem(1)))
                .andExpect(jsonPath("$.data.servicePackages[0].servicePackage").value("PREGNANCY_CHILDBIRTH"))
                .andExpect(jsonPath("$.data.servicePackages[0].referrals").value(1));
    }
}

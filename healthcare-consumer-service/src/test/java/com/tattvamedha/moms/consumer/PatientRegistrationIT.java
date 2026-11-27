package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Flow C (patient registration) against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientRegistrationIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor staff(UUID hospital) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "receptionist")
                        .claim("roles", List.of("RECEPTIONIST")))
                .authorities(Arrays.stream(new String[]{"healthcare.consumer.read", "healthcare.consumer.history.read", "healthcare.consumer.manage", "healthcare.consumer.create", "healthcare.consumer.update", "healthcare.consumer.contact.manage", "healthcare.consumer.consent.manage"})
                        .map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    private String patientJson(String mobile, String firstName) {
        return """
                {"patient":{"firstName":"%s","lastName":"Rao","gender":"FEMALE","dateOfBirth":"1990-04-12",
                 "mobile":"%s","city":"Kadapa","state":"Andhra Pradesh","postalCode":"516001"},
                 "registrationType":"OPD"}""".formatted(firstName, mobile);
    }

    @Test
    void registrationDuplicateDetectionAndCrossHospitalFlow() throws Exception {
        String mobile = "9" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));

        var created = mvc.perform(post("/api/v1/healthcare-consumers/patients").with(staff(HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON).content(patientJson(mobile, "Lakshmi")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("PATIENT_CREATED"))
                .andExpect(jsonPath("$.data.patient.uhid").exists())
                .andExpect(jsonPath("$.data.mrn").exists())
                .andExpect(jsonPath("$.traceId").exists())
                .andReturn();
        String body = created.getResponse().getContentAsString();
        String patientId = JsonPath.read(body, "$.data.patient.id");
        String uhid = JsonPath.read(body, "$.data.patient.uhid");
        String mrnA = JsonPath.read(body, "$.data.mrn");
        assertThat(uhid).startsWith("UHID-");
        assertThat(mrnA).startsWith("MRN-");

        // Same person again -> possible duplicate is reported, nothing created.
        mvc.perform(post("/api/v1/healthcare-consumers/patients").with(staff(HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON).content(patientJson(mobile, "lakshmi")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE_PATIENT"));

        // Hospital B cannot read the patient until registered there.
        mvc.perform(get("/api/v1/healthcare-consumers/patients/" + patientId).with(staff(HOSPITAL_B)))
                .andExpect(status().isNotFound());

        // Hospital B finds the person tenant-wide with minimal data (masked mobile).
        mvc.perform(get("/api/v1/healthcare-consumers/patients/lookup").param("uhid", uhid).with(staff(HOSPITAL_B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].patientId").value(patientId))
                .andExpect(jsonPath("$.data[0].registeredHere").value(false))
                .andExpect(jsonPath("$.data[0].maskedMobile").value("******" + mobile.substring(6)));

        // ... and registers them: same UHID, a different hospital MRN.
        var registeredB = mvc.perform(post("/api/v1/healthcare-consumers/patients/register-existing").with(staff(HOSPITAL_B))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patientId + "\",\"registrationType\":\"REFERRAL\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.patient.uhid").value(uhid))
                .andReturn();
        // MRNs are hospital-local sequences; the registration is a distinct record with its own MRN.
        String registrationB = JsonPath.read(registeredB.getResponse().getContentAsString(), "$.data.registrationId");
        String registrationA = JsonPath.read(body, "$.data.registrationId");
        assertThat(registrationB).isNotEqualTo(registrationA);
        assertThat((String) JsonPath.read(registeredB.getResponse().getContentAsString(), "$.data.mrn")).startsWith("MRN-");

        // Registering twice at the same hospital is rejected.
        mvc.perform(post("/api/v1/healthcare-consumers/patients/register-existing").with(staff(HOSPITAL_B))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patientId + "\",\"registrationType\":\"OPD\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ALREADY_REGISTERED"));

        // Clinical-access audit events were written to the outbox in the same transactions.
        Integer audits = jdbc.queryForObject(
                "select count(*) from outbox_events where destination_service='audit-service' and payload->>'patientId' = ?",
                Integer.class, patientId);
        // Registration at A + registration at B. The rejected cross-hospital read wrote nothing.
        assertThat(audits).isEqualTo(2);
    }

    @Test
    void validationErrorsAreFieldLevelAndFriendly() throws Exception {
        mvc.perform(post("/api/v1/healthcare-consumers/patients").with(staff(HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patient":{"firstName":"","gender":"FEMALE","dateOfBirth":"2999-01-01","mobile":"12345"},
                                 "registrationType":"OPD"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field=='patient.dateOfBirth')].message").value("Date of birth cannot be in the future"))
                .andExpect(jsonPath("$.errors[?(@.field=='patient.mobile')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field=='patient.firstName')]").exists());
    }
}

package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.test.web.servlet.MockMvc;

/** Patient lifecycle history and supervised merge against real PostgreSQL. */
/** Phase 11 scenario 1: patient registration as a receptionist does it, including double submission. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class RegistrationScenarioIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();
    static final String BASE = "/api/v1/healthcare-consumers";

    @Autowired MockMvc mvc;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "records.officer")
                        .claim("roles", List.of("RECEPTIONIST")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor clerk(UUID hospital) {
        return user(hospital, "healthcare.consumer.read", "healthcare.consumer.history.read", "healthcare.consumer.manage", "healthcare.consumer.create", "healthcare.consumer.update", "healthcare.consumer.contact.manage", "healthcare.consumer.consent.manage", "healthcare.consumer.status.update");
    }

    static JwtRequestPostProcessor supervisor(UUID hospital) {
        return user(hospital, "healthcare.consumer.read", "healthcare.consumer.history.read", "healthcare.consumer.manage", "healthcare.consumer.create", "healthcare.consumer.update", "healthcare.consumer.contact.manage", "healthcare.consumer.consent.manage", "healthcare.consumer.status.update",
                "healthcare.consumer.merge");
    }

    @org.springframework.beans.factory.annotation.Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    static String body(String first, String mobile, boolean confirm) {
        return """
                {"patient":{"firstName":"%s","lastName":"Verma","gender":"FEMALE","dateOfBirth":"1988-07-21",
                 "mobile":"%s","city":"Nagpur","state":"Maharashtra"},"registrationType":"OPD","confirmNotDuplicate":%s}"""
                .formatted(first, mobile, confirm);
    }

    static String mobile() {
        return "9" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
    }

    @Test
    void doubleSubmittedRegistrationCreatesOnePatient() throws Exception {
        String mobile = mobile();
        String key = "reg-" + UUID.randomUUID();
        var pool = Executors.newFixedThreadPool(3);
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            calls.add(() -> mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).header("Idempotency-Key", key)
                    .contentType(MediaType.APPLICATION_JSON).content(body("Nisha", mobile, false))).andReturn().getResponse().getContentAsString());
        }
        List<String> ids = new ArrayList<>();
        for (Future<String> f : pool.invokeAll(calls)) {
            ids.add(JsonPath.read(f.get(), "$.data.patient.id"));
        }
        pool.shutdown();
        assertThat(ids).hasSize(3);
        assertThat(new java.util.HashSet<>(ids)).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from patients where mobile = ?", Integer.class, mobile)).isEqualTo(1);
    }

    @Test
    void duplicatesAreFlaggedAndRequiredFieldsExplained() throws Exception {
        String mobile = mobile();
        mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON).content(body("Kiran", mobile, false)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.message").value("Patient registered successfully."));
        // The same person again without confirming: a friendly duplicate warning, nothing created.
        mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON).content(body("Kiran", mobile, false)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE_PATIENT"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("A patient with similar details may already exist.")));
        assertThat(jdbc.queryForObject("select count(*) from patients where mobile = ?", Integer.class, mobile)).isEqualTo(1);
        // Missing required data: 400 with field errors, no record.
        mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patient\":{\"lastName\":\"X\"},\"registrationType\":\"OPD\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
        // Malformed JSON and a malformed ID are client errors with friendly text.
        mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(get(BASE + "/patients/not-an-id").with(clerk(HOSPITAL_A)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("patientId"))));
    }

    @Test
    void anotherHospitalCannotOpenTheRecordUntilRegisteredThere() throws Exception {
        String created = mvc.perform(post(BASE + "/patients").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content(body("Meera", mobile(), true))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.patient.id");
        mvc.perform(get(BASE + "/patients/" + id).with(clerk(HOSPITAL_B))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
        // The hospital list shows the patient only where registered.
        String listB = mvc.perform(get(BASE + "/patients?q=Meera").with(clerk(HOSPITAL_B))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(listB, "$.data.content[*].patient.id")).doesNotContain(id);
        String listA = mvc.perform(get(BASE + "/patients?q=Meera").with(clerk(HOSPITAL_A))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(listA, "$.data.content[*].patient.id")).contains(id);
        // Registration history starts with the registration itself.
        mvc.perform(get(BASE + "/patients/" + id + "/history").with(clerk(HOSPITAL_A))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.statusChanges.length()").value(0));
    }
}

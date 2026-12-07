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
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientMergeIT {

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
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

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

    private String register(UUID hospital, String first, String mobile, String extra, boolean confirm) throws Exception {
        String json = """
                {"patient":{"firstName":"%s","lastName":"Reddy","gender":"MALE","dateOfBirth":"1984-02-10",
                 "mobile":"%s","city":"Kurnool","state":"Andhra Pradesh"%s},
                 "registrationType":"OPD","confirmNotDuplicate":%s}""".formatted(first, mobile, extra, confirm);
        String body = mvc.perform(post(BASE + "/patients").with(clerk(hospital)).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.patient.id");
    }

    @Test
    void statusHistoryAndSupervisedMerge() throws Exception {
        String mobile = "8" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
        String abha = String.format("%014d", java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, 99_999_999_999_999L));

        // Keeper registered at hospital A; duplicate registered at hospitals A and B with extra data.
        String keeper = register(HOSPITAL_A, "Ravi", mobile, "", false);
        String duplicate = register(HOSPITAL_A, "Ravi Kumar", mobile,
                ",\"abhaNumber\":\"" + abha + "\",\"email\":\"ravi@example.org\",\"bloodGroup\":\"B_POS\"", true);
        mvc.perform(post(BASE + "/patients/register-existing").with(clerk(HOSPITAL_B)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + duplicate + "\",\"registrationType\":\"OPD\"}")).andExpect(status().isCreated());
        mvc.perform(post(BASE + "/patient-contacts").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + duplicate + "\",\"contactType\":\"EMERGENCY\",\"fullName\":\"Sita Reddy\","
                        + "\"relationship\":\"SPOUSE\",\"mobile\":\"9876501234\",\"primaryContact\":true}"))
                .andExpect(status().isCreated());

        // Lifecycle history: ACTIVE -> INACTIVE -> ACTIVE is recorded with reasons.
        mvc.perform(patch(BASE + "/patients/" + keeper + "/status").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Moved abroad\"}")).andExpect(status().isOk());
        mvc.perform(patch(BASE + "/patients/" + keeper + "/status").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\",\"reason\":\"Returned\"}")).andExpect(status().isOk());
        mvc.perform(get(BASE + "/patients/" + keeper + "/history").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.statusChanges.length()").value(2))
                .andExpect(jsonPath("$.data.statusChanges[0].toStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.data.statusChanges[1].reason").value("Moved abroad"));

        // The patient had linked the duplicate to the Swastya app: the link must follow the person to the keeper.
        UUID appUser = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method,
                    linked_at, created_at, updated_at) VALUES (?, ?, ?, ?, 'SELF', 'ACTIVE', 'MOBILE_OTP', now(), now(), now())""",
                UUID.randomUUID(), TENANT, UUID.fromString(duplicate), appUser);

        // Merge needs the dedicated permission and a reason.
        String mergeBody = "{\"survivorPatientId\":\"" + keeper + "\",\"reason\":\"Same person registered twice\"}";
        mvc.perform(post(BASE + "/patients/" + duplicate + "/merge").with(clerk(HOSPITAL_A))
                .contentType(MediaType.APPLICATION_JSON).content(mergeBody)).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/patients/" + duplicate + "/merge").with(supervisor(HOSPITAL_A))
                .contentType(MediaType.APPLICATION_JSON).content("{\"survivorPatientId\":\"" + duplicate + "\",\"reason\":\"x\"}"))
                .andExpect(status().is4xxClientError());

        String merged = mvc.perform(post(BASE + "/patients/" + duplicate + "/merge").with(supervisor(HOSPITAL_A))
                        .contentType(MediaType.APPLICATION_JSON).content(mergeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PATIENT_MERGED"))
                .andExpect(jsonPath("$.data.patient.id").value(keeper))
                .andReturn().getResponse().getContentAsString();
        // Blank keeper fields were filled; recorded values were not overwritten.
        // The typed ABHA moved with the merge as an unverified, masked entry (Phase 22: never plaintext on the patient).
        assertThat((String) JsonPath.read(merged, "$.data.abha.status")).isEqualTo("VERIFICATION_PENDING");
        assertThat((String) JsonPath.read(merged, "$.data.abha.maskedNumber")).isEqualTo("XX-XXXX-XXXX-" + abha.substring(10));
        assertThat((Object) com.jayway.jsonpath.JsonPath.using(com.jayway.jsonpath.Configuration.defaultConfiguration().addOptions(com.jayway.jsonpath.Option.DEFAULT_PATH_LEAF_TO_NULL)).parse(merged).read("$.data.patient.abhaNumber")).isNull();
        assertThat((String) JsonPath.read(merged, "$.data.patient.email")).isEqualTo("ravi@example.org");
        assertThat((String) JsonPath.read(merged, "$.data.patient.bloodGroup")).isEqualTo("B_POS");
        assertThat((String) JsonPath.read(merged, "$.data.patient.firstName")).isEqualTo("Ravi");

        // The app link moved to the keeper; nothing still points at the retired duplicate.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_app_links WHERE user_account_id = ? AND patient_id = ? AND status = 'ACTIVE'",
                Integer.class, appUser, UUID.fromString(keeper))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_app_links WHERE patient_id = ? AND status = 'ACTIVE'",
                Integer.class, UUID.fromString(duplicate))).isZero();

        // Hospital B registration moved to the keeper (keeps its MRN); the contact was copied.
        mvc.perform(get(BASE + "/patients/" + keeper).with(clerk(HOSPITAL_B))).andExpect(status().isOk());
        mvc.perform(get(BASE + "/patients/" + keeper + "/contacts").with(clerk(HOSPITAL_A)))
                .andExpect(jsonPath("$.data[0].fullName").value("Sita Reddy"));

        // The duplicate is retired: MERGED, not editable, not mergeable again; history on both sides.
        mvc.perform(get(BASE + "/patients/" + duplicate + "/history").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mergedInto.survivorPatientId").value(keeper))
                .andExpect(jsonPath("$.data.statusChanges[0].toStatus").value("MERGED"));
        mvc.perform(get(BASE + "/patients/" + keeper + "/history").with(clerk(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.mergedIntoThis[0].sourcePatientId").value(duplicate))
                .andExpect(jsonPath("$.data.mergedIntoThis[0].movedRegistrations").value(1));
        mvc.perform(post(BASE + "/patients/" + duplicate + "/merge").with(supervisor(HOSPITAL_A))
                .contentType(MediaType.APPLICATION_JSON).content(mergeBody)).andExpect(status().is4xxClientError());
        mvc.perform(put(BASE + "/patients/" + duplicate).with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"X\",\"gender\":\"MALE\"}")).andExpect(status().is4xxClientError());
    }

    /** A corrected name or mobile is sent to the appointment service, which keeps a copy for its lists. */
    @Test
    void nameCorrectionIsSentToAppointments() throws Exception {
        String mobile = "7" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
        String id = register(HOSPITAL_A, "Lakshmi", mobile, "", true);
        String update = """
                {"firstName":"%s","lastName":"Reddy","gender":"FEMALE","dateOfBirth":"1984-02-10","mobile":"%s",
                 "city":"Kurnool","state":"Andhra Pradesh"}""";
        String count = "select count(*) from outbox_events where event_type = 'PATIENT_DETAILS_CHANGED' and aggregate_id = ?::uuid";

        mvc.perform(put(BASE + "/patients/" + id).with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content(update.formatted("Lakshmi Devi", mobile))).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(count, Integer.class, id)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "select payload->>'fullName' || '|' || destination_path from outbox_events where event_type = 'PATIENT_DETAILS_CHANGED' and aggregate_id = ?::uuid",
                String.class, id)).isEqualTo("Lakshmi Devi Reddy|/api/v1/appointments/internal/patient-details");

        // Saving without a name or mobile change sends nothing.
        mvc.perform(put(BASE + "/patients/" + id).with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content(update.formatted("Lakshmi Devi", mobile))).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(count, Integer.class, id)).isEqualTo(1);
    }
}

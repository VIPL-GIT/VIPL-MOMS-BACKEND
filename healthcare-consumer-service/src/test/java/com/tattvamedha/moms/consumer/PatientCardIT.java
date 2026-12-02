package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.consumer.card.PatientCardCode;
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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Phase 25b: one main barcode per patient; scanning finds the patient and opens nothing by itself. Synthetic data. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientCardIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();
    static final UUID OTHER_TENANT = UUID.randomUUID();
    static final String BASE = "/api/v1/healthcare-consumers";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor user(UUID tenant, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "test.user").claim("displayName", "TEST Reception"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor reception(UUID hospital) {
        return user(TENANT, hospital, "healthcare.consumer.read", "healthcare.consumer.create", "healthcare.consumer.card.manage");
    }

    static JwtRequestPostProcessor doctor(UUID hospital) {
        return user(TENANT, hospital, "healthcare.consumer.read", "healthcare.consumer.history.read", "patient.history.view");
    }

    String call(String method, String url, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        var b = "GET".equals(method) ? get(url) : post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
        return mvc.perform(b.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    String register(UUID hospital, String first) throws Exception {
        String mobile = "7" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
        String json = """
                {"patient":{"firstName":"%s","lastName":"Cardtest","gender":"FEMALE","dateOfBirth":"1979-06-15","mobile":"%s",
                 "city":"Hyderabad","state":"Telangana"},"registrationType":"OPD","confirmNotDuplicate":true}""".formatted(first, mobile);
        return JsonPath.read(call("POST", BASE + "/patients", reception(hospital), json, 201), "$.data.patient.id");
    }

    @Test
    void codeFormatAndCheckCharacter() {
        String code = PatientCardCode.generate();
        assertThat(code).startsWith("PC1.").hasSize(17);
        assertThat(PatientCardCode.valid(code)).isTrue();
        assertThat(PatientCardCode.valid(PatientCardCode.normalise(" " + code.toLowerCase() + " "))).isTrue();
        assertThat(PatientCardCode.valid(PatientCardCode.normalise(code.replace(".", "")))).isTrue();
        // One character misread: the check character catches it.
        char c = code.charAt(8);
        String wrong = code.substring(0, 8) + (c == 'A' ? 'B' : 'A') + code.substring(9);
        assertThat(PatientCardCode.valid(wrong)).isFalse();
    }

    @Test
    void onePatientOneCardScanFindsThePatientOnly() throws Exception {
        String p = register(HOSPITAL_A, "TEST Asha");
        String card = call("GET", BASE + "/patients/" + p + "/card", reception(HOSPITAL_A), null, 200);
        String code = JsonPath.read(card, "$.data.code");
        String uhid = JsonPath.read(card, "$.data.uhid");
        assertThat(PatientCardCode.valid(code)).isTrue();
        // Asking again returns the same card (one per patient).
        assertThat((String) JsonPath.read(call("GET", BASE + "/patients/" + p + "/card", doctor(HOSPITAL_A), null, 200), "$.data.code")).isEqualTo(code);

        // A doctor scans the card: the patient is found; the scan is audited.
        String scan = call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + code + "\"}", 200);
        assertThat((String) JsonPath.read(scan, "$.data.patientId")).isEqualTo(p);
        assertThat((String) JsonPath.read(scan, "$.data.matchedBy")).isEqualTo("CARD");
        assertThat((String) JsonPath.read(scan, "$.data.uhid")).isEqualTo(uhid);
        // Typed UHID and a scanner that drops the dot both work.
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + uhid.toLowerCase() + "\"}", 200),
                "$.data.matchedBy")).isEqualTo("UHID");
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + code.replace(".", "") + "\"}", 200),
                "$.data.patientId")).isEqualTo(p);

        // Misread code, unknown code, empty input.
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"PC1.ABCDEFGHJKLMA\"}", 422), "$.code"))
                .isIn("CARD_CODE_INVALID");
        String unknown = PatientCardCode.generate();
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + unknown + "\"}", 404), "$.code"))
                .isEqualTo("CARD_NOT_FOUND");
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\" \"}", 422), "$.code")).isEqualTo("SCAN_EMPTY");

        // Another organisation cannot find the patient with the card.
        call("POST", BASE + "/scan", user(OTHER_TENANT, UUID.randomUUID(), "healthcare.consumer.read"), "{\"code\":\"" + code + "\"}", 404);
        // Same organisation, hospital where the patient is not registered: found nowhere here.
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_B), "{\"code\":\"" + code + "\"}", 404), "$.code"))
                .isEqualTo("PATIENT_NOT_REGISTERED_HERE");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PATIENT_SCAN_REFUSED%' "
                + "and payload::text like '%PATIENT_NOT_REGISTERED_HERE%'", Integer.class)).isGreaterThan(0);
        // Without the patient read permission the scan is refused.
        call("POST", BASE + "/scan", user(TENANT, HOSPITAL_A, "admission.read"), "{\"code\":\"" + code + "\"}", 403);

        // Lost card: replacing needs the card permission and a reason; the old code stops working.
        call("POST", BASE + "/patients/" + p + "/card/replace", doctor(HOSPITAL_A), "{\"reason\":\"lost\"}", 403);
        call("POST", BASE + "/patients/" + p + "/card/replace", reception(HOSPITAL_A), "{\"reason\":\" \"}", 422);
        String replaced = call("POST", BASE + "/patients/" + p + "/card/replace", reception(HOSPITAL_A), "{\"reason\":\"TEST: card lost\"}", 200);
        String newCode = JsonPath.read(replaced, "$.data.code");
        assertThat(newCode).isNotEqualTo(code);
        assertThat(JsonPath.<List<String>>read(replaced, "$.data.previous[*].endReason")).containsExactly("TEST: card lost");
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + code + "\"}", 422), "$.code"))
                .isEqualTo("CARD_REPLACED");
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_A), "{\"code\":\"" + newCode + "\"}", 200), "$.data.patientId"))
                .isEqualTo(p);
        call("POST", BASE + "/patients/" + p + "/card/printed", reception(HOSPITAL_A), null, 200);
        assertThat(jdbc.queryForObject("select print_count from patient_cards where card_code = ?", Integer.class, newCode)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from patient_cards where patient_id = ?::uuid and status = 'ACTIVE'", Integer.class, p)).isEqualTo(1);

        // Registered at a second hospital: the same card works there too (one card per patient, not per hospital).
        call("POST", BASE + "/patients/register-existing", reception(HOSPITAL_B), "{\"patientId\":\"" + p + "\",\"registrationType\":\"OPD\"}", 201);
        assertThat((String) JsonPath.read(call("POST", BASE + "/scan", doctor(HOSPITAL_B), "{\"code\":\"" + newCode + "\"}", 200), "$.data.patientId"))
                .isEqualTo(p);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PATIENT_SCANNED%'", Integer.class)).isGreaterThan(0);
        // Refused scans are recorded too, even though the request itself fails and rolls back.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PATIENT_SCAN_REFUSED%' "
                + "and payload::text like '%CARD_REPLACED%'", Integer.class)).isGreaterThan(0);
    }

    @Test
    void patientAppShowsOnlyALinkedPatientsCard() throws Exception {
        String p = register(HOSPITAL_A, "Cardapp");
        UUID appUser = UUID.randomUUID();
        JwtRequestPostProcessor app = jwt().jwt(j -> j.subject(appUser.toString()).claim("username", "test.app"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("patient.self.read")));
        // Not linked yet: the card is not found (no hint that the patient exists).
        call("GET", BASE + "/me/patients/" + p + "/card", app, null, 404);
        jdbc.update("""
                INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method,
                  linked_at, created_at, updated_at, version)
                VALUES (?, ?, ?::uuid, ?, 'SELF', 'ACTIVE', 'MOBILE_OTP', now(), now(), now(), 0)""", UUID.randomUUID(), TENANT, p, appUser);
        String body = call("GET", BASE + "/me/patients/" + p + "/card", app, null, 200);
        String code = JsonPath.read(body, "$.data.code");
        assertThat(PatientCardCode.valid(code)).isTrue();
        // The patient sees no staff details (who issued or printed it, previous cards).
        assertThat(body).doesNotContainPattern("issuedByName\"\\s*:\\s*\"").doesNotContain("endReason");
        // The same code the desk sees, so the phone screen scans like the printed card.
        assertThat((String) JsonPath.read(call("GET", BASE + "/patients/" + p + "/card", reception(HOSPITAL_A), null, 200), "$.data.code"))
                .isEqualTo(code);
        // Staff permission is not enough for the patient endpoint, and the patient permission does not open staff endpoints.
        call("GET", BASE + "/me/patients/" + p + "/card", reception(HOSPITAL_A), null, 403);
        call("POST", BASE + "/scan", app, "{\"code\":\"" + code + "\"}", 403);
    }
}

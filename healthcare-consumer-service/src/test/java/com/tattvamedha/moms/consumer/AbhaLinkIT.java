package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.consumer.abha.AbhaLinkService;
import com.tattvamedha.moms.consumer.abha.AbhaLinkService.Verification;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.ParameterizedTypeReference;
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
 * Phase 22: ABHA linkage against real PostgreSQL. integration-service (ABDM verification) is replaced by a stub that
 * returns synthetic verification results; everything else is real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AbhaLinkIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID OTHER_TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();
    static final String BASE = "/api/v1/healthcare-consumers";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AbhaLinkService links;
    @MockitoBean InternalServiceClient client;

    /** Verification results integration-service would return, by ID. */
    final Map<UUID, Verification> verifications = new ConcurrentHashMap<>();

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void stubIntegration() {
        when(client.getOptional(eq("integration-service"), anyString(), any(), any(), any(ParameterizedTypeReference.class)))
                .thenAnswer(inv -> {
                    String path = inv.getArgument(1);
                    UUID id = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
                    Verification v = verifications.get(id);
                    return v == null ? Optional.empty() : Optional.of(ApiResponse.ok(v));
                });
    }

    static JwtRequestPostProcessor user(UUID tenant, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "front.desk")
                        .claim("roles", List.of("RECEPTIONIST")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor reception(UUID hospital) {
        return user(TENANT, hospital, "healthcare.consumer.read", "healthcare.consumer.create", "healthcare.consumer.update",
                "abdm.abha.verify", "abdm.abha.link");
    }

    static JwtRequestPostProcessor viewer(UUID hospital) {
        return user(TENANT, hospital, "healthcare.consumer.read", "abdm.abha.verify");
    }

    static String abhaDigits() {
        return "00" + String.format("%012d", ThreadLocalRandom.current().nextLong(1L, 999_999_999_999L));
    }

    static String dashed(String d) {
        return d.substring(0, 2) + "-" + d.substring(2, 6) + "-" + d.substring(6, 10) + "-" + d.substring(10);
    }

    private String register(JwtRequestPostProcessor who, String first, String last, String gender, String dob, String extra) throws Exception {
        String mobile = "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1, 999_999_999));
        String json = """
                {"patient":{"firstName":"%s","lastName":"%s","gender":"%s","dateOfBirth":"%s","mobile":"%s",
                 "city":"Kurnool","state":"Andhra Pradesh"%s},"registrationType":"OPD","confirmNotDuplicate":true}"""
                .formatted(first, last, gender, dob, mobile, extra);
        String body = mvc.perform(post(BASE + "/patients").with(who).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.patient.id");
    }

    private UUID verified(UUID tenant, UUID hospital, UUID patientId, String digits, String address, String name, String gender, int year) {
        UUID id = UUID.randomUUID();
        verifications.put(id, new Verification(id, tenant, hospital, patientId, "VERIFIED", "ABHA_MOBILE_OTP", "MOCK", true,
                digits, address, name, gender, year, null, Instant.now()));
        return id;
    }

    private String review(JwtRequestPostProcessor who, String patientId, UUID verificationId) throws Exception {
        return mvc.perform(post(BASE + "/patients/" + patientId + "/abha/review").with(who).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verificationId\":\"" + verificationId + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void typedAbhaIsStoredEncryptedPendingAndFoundOnlyByExactMatch() throws Exception {
        String digits = abhaDigits();
        String id = register(reception(HOSPITAL_A), "Kiran", "Typedabha", "MALE", "1990-05-01", ",\"abhaNumber\":\"" + dashed(digits) + "\"");
        // Not on the patient row; encrypted + hashed in the link table; masked in the response.
        Map<String, Object> row = jdbc.queryForMap("SELECT abha_number, abha_address FROM patients WHERE id = ?::uuid", id);
        assertThat(row.get("abha_number")).isNull();
        Map<String, Object> link = jdbc.queryForMap("SELECT * FROM patient_abha_links WHERE patient_id = ?::uuid", id);
        assertThat(link.get("status")).isEqualTo("VERIFICATION_PENDING");
        assertThat(link.get("source")).isEqualTo("MANUAL_ENTRY");
        assertThat((String) link.get("abha_number_cipher")).doesNotContain(digits);
        assertThat((String) link.get("abha_number_hash")).hasSize(64).doesNotContain(digits);
        mvc.perform(get(BASE + "/patients/" + id + "/abha").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.status").value("VERIFICATION_PENDING"))
                .andExpect(jsonPath("$.data.maskedNumber").value("XX-XXXX-XXXX-" + digits.substring(10)))
                .andExpect(jsonPath("$.data.canConfirm").value(false));

        // Local search: exact ABHA (any spelling) finds it; a partial ABHA does not; ABHA mode refuses partials.
        mvc.perform(get(BASE + "/patients").param("q", dashed(digits)).with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].patient.id").value(id))
                .andExpect(jsonPath("$.data.content[0].abha.status").value("VERIFICATION_PENDING"));
        mvc.perform(get(BASE + "/patients").param("q", digits).param("field", "ABHA").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(BASE + "/patients").param("q", digits.substring(0, 8)).param("field", "ABHA").with(viewer(HOSPITAL_A)))
                .andExpect(status().isUnprocessableEntity());
        // Hospital scope: B has no registration of this patient.
        mvc.perform(get(BASE + "/patients").param("q", digits).with(viewer(HOSPITAL_B)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(BASE + "/patients/" + id + "/abha").with(viewer(HOSPITAL_B))).andExpect(status().isNotFound());

        // A second registration with the same typed ABHA is refused (duplicate prevention).
        String json = """
                {"patient":{"firstName":"Other","lastName":"Person","gender":"FEMALE","dateOfBirth":"1991-01-01","mobile":"9811111111",
                 "city":"Kurnool","state":"Andhra Pradesh","abhaNumber":"%s"},"registrationType":"OPD","confirmNotDuplicate":true}""".formatted(digits);
        mvc.perform(post(BASE + "/patients").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ABHA_EXISTS"));
    }

    @Test
    void verifyReviewConfirmKeepsUhidAndBlocksDuplicateLinks() throws Exception {
        String digits = abhaDigits();
        String address = "ravi" + digits.substring(8) + "@mock";
        String id = register(reception(HOSPITAL_A), "Ravi", "Testpatient", "MALE", "1984-02-10", "");
        String uhid = jdbc.queryForObject("SELECT uhid FROM patients WHERE id = ?::uuid", String.class, id);
        mvc.perform(get(BASE + "/patients/" + id + "/abha").with(viewer(HOSPITAL_A))).andExpect(jsonPath("$.data.status").value("NOT_LINKED"));

        UUID v1 = verified(TENANT, HOSPITAL_A, UUID.fromString(id), digits, address, "RAVI TESTPATIENT", "M", 1984);
        String reviewed = review(reception(HOSPITAL_A), id, v1);
        assertThat((String) JsonPath.read(reviewed, "$.data.link.status")).isEqualTo("VERIFIED");
        assertThat((List<Boolean>) JsonPath.read(reviewed, "$.data.comparison[*].matches")).containsOnly(true);
        String linkId = JsonPath.read(reviewed, "$.data.link.linkId");
        // Reviewing the same verification again is idempotent.
        assertThat((String) JsonPath.read(review(reception(HOSPITAL_A), id, v1), "$.data.link.linkId")).isEqualTo(linkId);

        // Viewer may verify but not link.
        mvc.perform(post(BASE + "/patients/" + id + "/abha/confirm").with(viewer(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"linkId\":\"" + linkId + "\"}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/patients/" + id + "/abha/confirm").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"" + linkId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LINKED"))
                .andExpect(jsonPath("$.data.simulated").value(true))
                .andExpect(jsonPath("$.data.maskedAddress").value(org.hamcrest.Matchers.endsWith("@mock")));
        verify(client, atLeastOnce()).post(eq("integration-service"), eq("/api/v1/integrations/internal/abdm/verifications/" + v1 + "/consume"),
                eq(TENANT), eq(HOSPITAL_A), anyString(), any(), any(ParameterizedTypeReference.class));
        // UHID preserved.
        assertThat(jdbc.queryForObject("SELECT uhid FROM patients WHERE id = ?::uuid", String.class, id)).isEqualTo(uhid);
        // Address search finds it (exact).
        mvc.perform(get(BASE + "/patients").param("q", address.toUpperCase()).with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.content[0].patient.uhid").value(uhid));

        // Reception's "already registered?" check for a fresh verification of the same ABHA finds this patient.
        UUID fresh = verified(TENANT, HOSPITAL_A, null, digits, null, "Ravi Testpatient", "M", 1984);
        mvc.perform(get(BASE + "/abha/verifications/" + fresh + "/matches").with(reception(HOSPITAL_A)))
                .andExpect(jsonPath("$.data[0].uhid").value(uhid))
                .andExpect(jsonPath("$.data[0].linkStatus").value("LINKED"));
        mvc.perform(get(BASE + "/abha/verifications/" + fresh + "/matches").with(user(TENANT, HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isForbidden());

        // Another patient verifies the same ABHA: review flags it, confirmation is refused.
        String other = register(reception(HOSPITAL_A), "Ravi", "Testpatient", "MALE", "1984-02-10", "");
        UUID v2 = verified(TENANT, HOSPITAL_A, UUID.fromString(other), digits, address, "Ravi Testpatient", "M", 1984);
        String r2 = review(reception(HOSPITAL_A), other, v2);
        assertThat((String) JsonPath.read(r2, "$.data.link.status")).isEqualTo("REQUIRES_REVIEW");
        assertThat((String) JsonPath.read(r2, "$.data.duplicateUhid")).isEqualTo(uhid);
        assertThat((Boolean) JsonPath.read(r2, "$.data.link.canConfirm")).isFalse();
        mvc.perform(post(BASE + "/patients/" + other + "/abha/confirm").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"" + JsonPath.read(r2, "$.data.link.linkId") + "\",\"reason\":\"Same person, checked documents\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ABHA_LINKED_ELSEWHERE"));

        // The same ABHA in another organisation is independent (no cross-tenant visibility).
        assertThat(links.patientsWith(OTHER_TENANT, digits)).isEmpty();

        // Revoke: back to Not linked, history kept.
        mvc.perform(post(BASE + "/patients/" + id + "/abha/revoke").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Linked in error\"}")).andExpect(jsonPath("$.data.status").value("NOT_LINKED"));
        mvc.perform(get(BASE + "/patients/" + id + "/abha/history").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data[0].action").value("REVOKED"))
                .andExpect(jsonPath("$.data[*].action").value(org.hamcrest.Matchers.hasItems("VERIFIED", "LINKED", "REVOKED")));
    }

    @Test
    void mismatchNeedsReasonAndFailedVerificationIsRecorded() throws Exception {
        String digits = abhaDigits();
        String id = register(reception(HOSPITAL_A), "Meena", "Kumari", "FEMALE", "1975-03-03", ",\"abhaNumber\":\"" + digits + "\"");
        // Failed verification marks the typed entry as failed.
        UUID failed = UUID.randomUUID();
        verifications.put(failed, new Verification(failed, TENANT, HOSPITAL_A, UUID.fromString(id), "FAILED", "ABHA_MOBILE_OTP", "MOCK", true,
                null, null, null, null, null, "The code is not correct.", null));
        String r = review(reception(HOSPITAL_A), id, failed);
        assertThat((String) JsonPath.read(r, "$.data.verificationStatus")).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT status FROM patient_abha_links WHERE patient_id = ?::uuid ORDER BY created_at DESC LIMIT 1",
                String.class, id)).isEqualTo("VERIFICATION_FAILED");

        // Verified, but name and year differ: review needed.
        UUID v = verified(TENANT, HOSPITAL_A, UUID.fromString(id), digits, null, "Meena Testpatient", "F", 1976);
        String reviewed = review(reception(HOSPITAL_A), id, v);
        assertThat((String) JsonPath.read(reviewed, "$.data.link.status")).isEqualTo("REQUIRES_REVIEW");
        assertThat((Boolean) JsonPath.read(reviewed, "$.data.link.requiresReason")).isTrue();
        String linkId = JsonPath.read(reviewed, "$.data.link.linkId");
        mvc.perform(post(BASE + "/patients/" + id + "/abha/confirm").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"" + linkId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ABHA_REVIEW_REASON_REQUIRED"));
        mvc.perform(post(BASE + "/patients/" + id + "/abha/confirm").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"" + linkId + "\",\"reason\":\"Surname changed after marriage; ID card seen\"}"))
                .andExpect(jsonPath("$.data.status").value("LINKED"));
        // A verification of another organisation is not usable here.
        UUID foreign = verified(OTHER_TENANT, HOSPITAL_A, null, abhaDigits(), null, "X Y", "F", 1975);
        String other = register(reception(HOSPITAL_A), "Lata", "Rao", "FEMALE", "1980-01-01", "");
        mvc.perform(post(BASE + "/patients/" + other + "/abha/review").with(reception(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"verificationId\":\"" + foreign + "\"}")).andExpect(status().isNotFound());
    }

    @Test
    void searchModesAndInternalMatch() throws Exception {
        String id = register(reception(HOSPITAL_A), "Sunita", "Searchmode", "FEMALE", "1988-08-08", "");
        Map<String, Object> p = jdbc.queryForMap("""
                SELECT p.uhid, p.mobile, r.mrn FROM patients p JOIN patient_registrations r ON r.patient_id = p.id
                WHERE p.id = ?::uuid AND r.hospital_id = ?""", id, HOSPITAL_A);
        mvc.perform(get(BASE + "/patients").param("q", (String) p.get("uhid")).param("field", "UHID").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.content[0].patient.id").value(id));
        mvc.perform(get(BASE + "/patients").param("q", (String) p.get("mrn")).param("field", "MRN").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.content[0].patient.id").value(id));
        mvc.perform(get(BASE + "/patients").param("q", "+91 " + p.get("mobile")).param("field", "MOBILE").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.content[0].patient.id").value(id));
        mvc.perform(get(BASE + "/patients").param("q", "searchmode").param("field", "NAME").with(viewer(HOSPITAL_A)))
                .andExpect(jsonPath("$.data.content[0].patient.id").value(id));
        mvc.perform(get(BASE + "/patients").param("q", "x").param("field", "AADHAAR").with(viewer(HOSPITAL_A)))
                .andExpect(status().isUnprocessableEntity());
        // MRN search in another hospital finds nothing (hospital scope).
        mvc.perform(get(BASE + "/patients").param("q", (String) p.get("mrn")).param("field", "MRN").with(viewer(HOSPITAL_B)))
                .andExpect(jsonPath("$.data.totalElements").value(0));

        // Internal match is for services only.
        String digits = abhaDigits();
        links.recordManualEntry(TENANT, HOSPITAL_A, UUID.fromString(id), digits, null);
        mvc.perform(post(BASE + "/internal/abha/match").with(viewer(HOSPITAL_A)).header("X-Tenant-Id", TENANT.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"abhaNumber\":\"" + digits + "\"}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/internal/abha/match").with(user(TENANT, HOSPITAL_A, "internal.service"))
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL_A.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"abhaNumber\":\"" + digits + "\"}"))
                .andExpect(jsonPath("$.data[0].patientId").value(id))
                .andExpect(jsonPath("$.data[0].registeredHere").value(true));
        // The internal identity read only serves a LINKED ABHA.
        mvc.perform(get(BASE + "/internal/abha/patients/" + id).with(user(TENANT, HOSPITAL_A, "internal.service"))
                .header("X-Tenant-Id", TENANT.toString())).andExpect(status().isNotFound());
    }

    @Test
    void legacyPlaintextValuesMoveIntoEncryptedLinks() {
        UUID patient = UUID.randomUUID();
        UUID merged = UUID.randomUUID();
        String digits = abhaDigits();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, status, abha_number, abha_address, created_at, updated_at)
                VALUES (?, ?, ?, 'Legacy', 'Entry', 'MALE', 'ACTIVE', ?, 'legacy.entry@abdm', now(), now()),
                       (?, ?, ?, 'Merged', 'Entry', 'MALE', 'MERGED', NULL, 'Not An Address', now(), now())""",
                patient, TENANT, "LEG" + digits.substring(6), digits, merged, TENANT, "MRG" + digits.substring(6));
        UUID after = null;
        while (true) {
            AbhaLinkService.LegacyBatch b = links.migrateLegacyBatch(after, 50);
            if (b.lastId() == null) {
                break;
            }
            after = b.lastId();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patients WHERE id IN (?, ?) AND (abha_number IS NOT NULL OR abha_address IS NOT NULL)",
                Integer.class, patient, merged)).isZero();
        assertThat(links.summary(TENANT, patient).status()).isEqualTo("VERIFICATION_PENDING");
        assertThat(links.summary(TENANT, patient).maskedAddress()).isEqualTo("le**********@abdm");
        assertThat(links.patientsWith(TENANT, digits)).containsExactly(patient);
        // The merged record's (invalid) value is kept encrypted, closed, with the reason.
        Map<String, Object> closed = jdbc.queryForMap("SELECT status, revoke_reason, abha_address_cipher FROM patient_abha_links WHERE patient_id = ?", merged);
        assertThat(closed.get("status")).isEqualTo("REVOKED");
        assertThat((String) closed.get("revoke_reason")).contains("merged");
        assertThat((String) closed.get("abha_address_cipher")).doesNotContain("Not An Address");
    }
}

package com.tattvamedha.moms.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.history.HistoryEvent;
import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.integration.abdm.AbdmCallbackGuard;
import com.tattvamedha.moms.integration.abdm.HiuService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
 * Phase 22: the ABDM integration boundary against real PostgreSQL, in MOCK mode (the simulator) — nothing here
 * talks to ABDM. Other MOMS services are stubbed at the InternalServiceClient.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AbdmIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.abdm.client-id", () -> "");
        r.add("moms.abdm.client-secret", () -> "");
    }

    static final String BASE = "/api/v1/integrations/abdm";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AbdmCallbackGuard guard;
    @Autowired HiuService hiu;
    @MockitoBean InternalServiceClient client;

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();
    final UUID otherHospital = UUID.randomUUID();
    final UUID patient = UUID.randomUUID();
    final UUID otherPatient = UUID.randomUUID();
    /** Patients whose ABHA healthcare-consumer reports as LINKED. */
    final Set<UUID> linked = ConcurrentHashMap.newKeySet();
    List<HistoryEvent> treatmentEvents = List.of();

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void stubServices() {
        when(client.getOptional(anyString(), anyString(), any(), any(), any(ParameterizedTypeReference.class))).thenAnswer(inv -> {
            String service = inv.getArgument(0);
            String path = inv.getArgument(1);
            if (path.endsWith("/summary")) {
                UUID id = UUID.fromString(path.split("/")[5]);
                return Optional.of(ApiResponse.ok(new PatientRef(id, tenant, inv.getArgument(3), "UHID-" + id.toString().substring(0, 6),
                        "MRN-1", "Asha Testpatient", "FEMALE", LocalDate.of(1990, 4, 4), "UNKNOWN", "9800000001", "ACTIVE")));
            }
            if (path.contains("/internal/abha/patients/")) {
                UUID id = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
                return linked.contains(id) ? Optional.of(ApiResponse.ok(Map.of("abhaAddress", "asha.testpatient@mock", "abhaNumber",
                        "00111122220001", "environment", "MOCK"))) : Optional.empty();
            }
            if (path.contains("/internal/history/events")) {
                return Optional.of(ApiResponse.ok(new HistoryPage("treatment-service".equals(service) ? treatmentEvents : List.of(), null, List.of())));
            }
            return Optional.empty();
        });
        when(client.post(eq("healthcare-consumer-service"), contains("/internal/abha/match"), any(), any(), isNull(), any(),
                any(ParameterizedTypeReference.class))).thenReturn(ApiResponse.ok(List.of(Map.of("patientId", patient.toString(),
                "uhid", "UHID-1", "displayName", "Asha Testpatient", "linkStatus", "LINKED", "registeredHere", true))));
    }

    JwtRequestPostProcessor user(UUID hospitalId, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospitalId.toString())
                        .claim("username", "abdm.tester")
                        .claim("roles", List.of("STAFF")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    JwtRequestPostProcessor admin(UUID h) {
        return user(h, "abdm.settings.manage", "abdm.audit.read", "abdm.hip.manage", "abdm.hiu.manage", "abdm.consent.manage");
    }

    JwtRequestPostProcessor reception(UUID h) {
        return user(h, "abdm.abha.verify", "abdm.abha.link", "abdm.scan_share", "healthcare.consumer.read");
    }

    JwtRequestPostProcessor doctor(UUID h) {
        return user(h, "abdm.external_records.request", "abdm.external_records.read", "healthcare.consumer.read");
    }

    JwtRequestPostProcessor internal() {
        return user(hospital, "internal.service");
    }

    void settings(UUID h, String json) throws Exception {
        mvc.perform(put(BASE + "/settings").with(admin(h)).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk());
    }

    void mockMode(UUID h) throws Exception {
        settings(h, """
                {"environment":"MOCK","abhaVerificationEnabled":true,"abhaCreationEnabled":true,"scanShareEnabled":true,
                 "hipEnabled":true,"hiuEnabled":true,"defaultConsentDays":30}""");
    }

    String start(String identifier) throws Exception {
        return mvc.perform(post(BASE + "/verifications").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patient + "\",\"method\":\"ABHA_MOBILE_OTP\",\"identifier\":\"" + identifier + "\"}"))
                .andReturn().getResponse().getContentAsString();
    }

    String confirm(String id, String otp) throws Exception {
        return mvc.perform(post(BASE + "/verifications/" + id + "/confirm").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"otp\":\"" + otp + "\"}")).andReturn().getResponse().getContentAsString();
    }

    @Test
    void settingsAreHospitalScopedAndNeverHoldSecrets() throws Exception {
        mvc.perform(get(BASE + "/settings").with(admin(hospital)))
                .andExpect(jsonPath("$.data.settings.environment").value("DISABLED"))
                .andExpect(jsonPath("$.data.credentialsConfigured").value(false));
        // Disabled: verification refused with a clear message.
        mvc.perform(post(BASE + "/verifications").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ABHA_MOBILE_OTP\",\"identifier\":\"asha.testpatient@mock\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ABDM_DISABLED"));
        // Only settings managers change settings.
        mvc.perform(put(BASE + "/settings").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"environment\":\"MOCK\"}")).andExpect(status().isForbidden());
        // Sandbox needs the HFR ID when HIP / Scan & Share are on; without credentials it is "awaiting credentials".
        mvc.perform(put(BASE + "/settings").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"environment\":\"SANDBOX\",\"hipEnabled\":true}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("HIP_ID_REQUIRED"));
        settings(hospital, "{\"environment\":\"SANDBOX\",\"hipId\":\"IT-HIP-" + hospital.toString().substring(0, 8) + "\",\"hipEnabled\":true}");
        mvc.perform(get(BASE + "/settings").with(admin(hospital)))
                .andExpect(jsonPath("$.data.readinessState").value("AWAITING_CREDENTIALS"))
                .andExpect(jsonPath("$.data.simulated").value(false));
        mvc.perform(post(BASE + "/settings/test-connection").with(admin(hospital)))
                .andExpect(jsonPath("$.data.state").value("AWAITING_CREDENTIALS"));
        mvc.perform(get(BASE + "/settings").with(admin(hospital)))
                .andExpect(jsonPath("$.data.lastCheck.state").value("AWAITING_CREDENTIALS"));
        // Sandbox operations are refused truthfully, not faked.
        mvc.perform(post(BASE + "/verifications").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ABHA_MOBILE_OTP\",\"identifier\":\"asha.testpatient@mock\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("AWAITING_CREDENTIALS"));
        // Another hospital of the organisation is unaffected.
        mvc.perform(get(BASE + "/settings").with(admin(otherHospital))).andExpect(jsonPath("$.data.settings.environment").value("DISABLED"));
        // No column can hold a secret.
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_name = 'abdm_settings'", String.class))
                .noneMatch(c -> c.contains("secret") || c.contains("password") || c.contains("token"));

        // ABDM callbacks: no MOMS login needed to reach them, but unknown facilities and unverified tokens are refused.
        mvc.perform(post(BASE + "/callbacks/v3/hip/patient/share").header("X-HIP-ID", "UNKNOWN-HIP").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/callbacks/v3/hip/patient/share").header("X-HIP-ID", "IT-HIP-" + hospital.toString().substring(0, 8))
                        .header("Authorization", "Bearer forged").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("ABDM_CALLBACK_UNAUTHENTICATED"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM abdm_scan_share_tokens WHERE hospital_id = ?", Integer.class, hospital)).isZero();
    }

    @Test
    void otpVerificationInMockMode() throws Exception {
        mockMode(hospital);
        mvc.perform(post(BASE + "/verifications").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ABHA_MOBILE_OTP\",\"identifier\":\"12345\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVALID_ABHA"));
        assertThat((String) JsonPath.read(start("99-9999-9999-9999"), "$.code")).isEqualTo("ABHA_NOT_FOUND");
        // Doctors without abdm.abha.verify cannot start a verification.
        mvc.perform(post(BASE + "/verifications").with(doctor(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"method\":\"ABHA_MOBILE_OTP\",\"identifier\":\"asha.testpatient@mock\"}")).andExpect(status().isForbidden());

        String started = start("00-1111-2222-0001");
        assertThat((Boolean) JsonPath.read(started, "$.data.simulated")).isTrue();
        assertThat((String) JsonPath.read(started, "$.data.hint")).contains("123456");
        assertThat((String) JsonPath.read(started, "$.data.identifierMasked")).isEqualTo("XX-XXXX-XXXX-0001");
        String id = JsonPath.read(started, "$.data.verificationId");
        // Wrong code twice: retry allowed; third: failed.
        assertThat((Integer) JsonPath.read(confirm(id, "000000"), "$.data.attemptsLeft")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(confirm(id, "111111"), "$.data.attemptsLeft")).isEqualTo(1);
        assertThat((String) JsonPath.read(confirm(id, "222222"), "$.data.status")).isEqualTo("FAILED");
        assertThat((String) JsonPath.read(confirm(id, "123456"), "$.code")).isEqualTo("VERIFICATION_CLOSED");

        // Expired verification.
        String expiring = JsonPath.read(start("asha.testpatient@mock"), "$.data.verificationId");
        jdbc.update("UPDATE abdm_verifications SET expires_at = now() - interval '1 minute' WHERE id = ?::uuid", expiring);
        assertThat((String) JsonPath.read(confirm(expiring, "123456"), "$.data.status")).isEqualTo("EXPIRED");

        // Correct code: verified, masked profile only.
        String good = JsonPath.read(start("asha.testpatient@mock"), "$.data.verificationId");
        // Another hospital cannot complete it.
        mvc.perform(post(BASE + "/verifications/" + good + "/confirm").with(reception(otherHospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"otp\":\"123456\"}")).andExpect(status().isNotFound());
        String ok = confirm(good, "123456");
        assertThat((String) JsonPath.read(ok, "$.data.status")).isEqualTo("VERIFIED");
        assertThat((String) JsonPath.read(ok, "$.data.profile.abhaNumberMasked")).isEqualTo("XX-XXXX-XXXX-0001");
        assertThat(ok).doesNotContain("00111122220001");
        // No OTP or transaction kept; profile encrypted.
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM abdm_verifications WHERE id = ?::uuid", good);
        assertThat(row.get("gateway_txn_cipher")).isNull();
        assertThat(row.values().stream().map(String::valueOf)).noneMatch(v -> v.contains("123456") || v.contains("asha.testpatient"));

        // Internal read: services only, full identifiers; then consumed once.
        mvc.perform(get("/api/v1/integrations/internal/abdm/verifications/" + good).with(reception(hospital)).header("X-Tenant-Id", tenant.toString()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/integrations/internal/abdm/verifications/" + good).with(internal()).header("X-Tenant-Id", tenant.toString()))
                .andExpect(jsonPath("$.data.abhaNumber").value("00111122220001"))
                .andExpect(jsonPath("$.data.simulated").value(true));
        mvc.perform(get("/api/v1/integrations/internal/abdm/verifications/" + good).with(internal()).header("X-Tenant-Id", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/integrations/internal/abdm/verifications/" + good + "/consume").with(internal())
                        .header("X-Tenant-Id", tenant.toString()).contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + patient + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/integrations/internal/abdm/verifications/" + good + "/consume").with(internal())
                        .header("X-Tenant-Id", tenant.toString()).contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + otherPatient + "\"}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/integrations/internal/abdm/verifications/" + good).with(internal()).header("X-Tenant-Id", tenant.toString()))
                .andExpect(jsonPath("$.data.status").value("CONSUMED"))
                .andExpect(jsonPath("$.data.abhaNumber").doesNotExist());

        // Mock "Create ABHA" gives a synthetic identity from the patient's details, labelled mock.
        mvc.perform(post(BASE + "/abha/mock-create").with(user(hospital, "abdm.abha.create")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + patient + "\"}"))
                .andExpect(jsonPath("$.data.status").value("VERIFIED"))
                .andExpect(jsonPath("$.data.simulated").value(true))
                .andExpect(jsonPath("$.data.profile.fullName").value("Asha Testpatient"));
        // Activity log, no identifiers.
        String activity = mvc.perform(get(BASE + "/activity").with(admin(hospital))).andReturn().getResponse().getContentAsString();
        assertThat(activity).contains("ABHA_VERIFIED").doesNotContain("00111122220001").doesNotContain("asha.testpatient@mock");
        mvc.perform(get(BASE + "/activity").with(reception(hospital))).andExpect(status().isForbidden());
    }

    @Test
    void scanShareQueueIsIdempotentAndReplayProtected() throws Exception {
        mockMode(hospital);
        mvc.perform(get(BASE + "/scan-share/facility-qr").with(reception(hospital))).andExpect(jsonPath("$.data.available").value(false));
        String token = mvc.perform(post(BASE + "/scan-share/simulate").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"asha.testpatient@mock\",\"counterCode\":\"REG-1\"}"))
                .andExpect(jsonPath("$.data.tokenNumber").value("001"))
                .andExpect(jsonPath("$.data.simulated").value(true))
                .andExpect(jsonPath("$.data.abhaAddressMasked").value("as**************@mock"))
                .andReturn().getResponse().getContentAsString();
        String tokenId = JsonPath.read(token, "$.data.id");
        mvc.perform(get(BASE + "/scan-share/tokens").with(reception(hospital)))
                .andExpect(jsonPath("$.data[0].id").value(tokenId))
                .andExpect(jsonPath("$.data[0].displayName").value("Asha Testpatient"))
                .andExpect(jsonPath("$.data[0].matches[0].uhid").value("UHID-1"));
        // Another hospital does not see it.
        mockMode(otherHospital);
        mvc.perform(get(BASE + "/scan-share/tokens").with(reception(otherHospital))).andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get(BASE + "/scan-share/tokens/" + tokenId).with(reception(otherHospital))).andExpect(status().isNotFound());
        // Unauthorised role.
        mvc.perform(get(BASE + "/scan-share/tokens").with(doctor(hospital))).andExpect(status().isForbidden());
        // The share's verification can be linked by healthcare-consumer (internal read).
        String verificationId = JsonPath.read(token, "$.data.verificationId");
        mvc.perform(get("/api/v1/integrations/internal/abdm/verifications/" + verificationId).with(internal()).header("X-Tenant-Id", tenant.toString()))
                .andExpect(jsonPath("$.data.method").value("SCAN_SHARE"))
                .andExpect(jsonPath("$.data.status").value("VERIFIED"));
        mvc.perform(post(BASE + "/scan-share/tokens/" + tokenId + "/close").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"LINKED\",\"patientId\":\"" + patient + "\"}")).andExpect(jsonPath("$.data.status").value("LINKED"));
        mvc.perform(post(BASE + "/scan-share/tokens/" + tokenId + "/close").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"outcome\":\"DISMISSED\"}")).andExpect(jsonPath("$.code").value("TOKEN_CLOSED"));

        // Callback guard: duplicates and stale timestamps are not processed.
        String rid = "it-" + UUID.randomUUID();
        assertThat(guard.admit("it/path", rid, Instant.now().toString(), "MOCK", tenant, hospital)).isEqualTo(AbdmCallbackGuard.Verdict.ACCEPTED);
        assertThat(guard.admit("it/path", rid, Instant.now().toString(), "MOCK", tenant, hospital)).isEqualTo(AbdmCallbackGuard.Verdict.DUPLICATE);
        assertThat(guard.admit("it/path", "it-" + UUID.randomUUID(), Instant.now().minus(10, ChronoUnit.MINUTES).toString(), "MOCK", tenant, hospital))
                .isEqualTo(AbdmCallbackGuard.Verdict.STALE);
        assertThat(guard.admit("it/path", "it-" + UUID.randomUUID(), "yesterday", "MOCK", tenant, hospital)).isEqualTo(AbdmCallbackGuard.Verdict.INVALID);
    }

    HistoryEvent event(String type, UUID patientId, UUID hospitalId, UUID entityId) {
        return new HistoryEvent(UUID.randomUUID().toString(), "k-" + entityId, type, "CONSULTATION", patientId, "Asha", hospitalId, entityId, null,
                null, "Dr. Test", "DOCTOR", Instant.now().minus(2, ChronoUnit.DAYS), Instant.now(), "COMPLETED", "treatment-service",
                "Encounter", entityId, "General medicine consultation", true);
    }

    @Test
    void hipCareContextsLinkingAndFhir() throws Exception {
        mockMode(hospital);
        UUID encounter = UUID.randomUUID();
        treatmentEvents = List.of(event("ENCOUNTER_COMPLETED", patient, hospital, encounter),
                event("PRESCRIPTION_ISSUED", patient, hospital, UUID.randomUUID()),
                event("ENCOUNTER_COMPLETED", otherPatient, hospital, UUID.randomUUID()),     // another patient: ignored
                event("ENCOUNTER_COMPLETED", patient, otherHospital, UUID.randomUUID()),    // another hospital: ignored
                event("VITALS_RECORDED", patient, hospital, UUID.randomUUID()));            // not a shareable record
        String refreshed = mvc.perform(post(BASE + "/patients/" + patient + "/care-contexts/refresh").with(admin(hospital)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(refreshed, "$.data.added")).isEqualTo(2);
        assertThat((List<String>) JsonPath.read(refreshed, "$.data.careContexts[*].hiType")).containsExactlyInAnyOrder("OPConsultation", "Prescription");
        assertThat((Integer) JsonPath.read(mvc.perform(post(BASE + "/patients/" + patient + "/care-contexts/refresh").with(admin(hospital)))
                .andReturn().getResponse().getContentAsString(), "$.data.added")).isZero();
        List<String> opd = JsonPath.read(refreshed, "$.data.careContexts[?(@.hiType=='OPConsultation')].id");
        String ccId = opd.get(0);

        // Linking needs a linked ABHA.
        mvc.perform(post(BASE + "/patients/" + patient + "/care-contexts/link").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"careContextIds\":[\"" + ccId + "\"]}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ABHA_NOT_LINKED"));
        linked.add(patient);
        mvc.perform(post(BASE + "/patients/" + patient + "/care-contexts/link").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"careContextIds\":[\"" + ccId + "\"]}"))
                .andExpect(jsonPath("$.data[?(@.id=='" + ccId + "')].linkStatus").value("LINKED"))
                .andExpect(jsonPath("$.data[?(@.id=='" + ccId + "')].environment").value("MOCK"));
        // Other hospital cannot see or render it.
        mvc.perform(get(BASE + "/care-contexts/" + ccId + "/fhir").with(admin(otherHospital))).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/patients/" + patient + "/care-contexts").with(admin(otherHospital))).andExpect(jsonPath("$.data.length()").value(0));
        // FHIR document bundle.
        mvc.perform(get(BASE + "/care-contexts/" + ccId + "/fhir").with(admin(hospital)))
                .andExpect(jsonPath("$.data.resourceType").value("Bundle"))
                .andExpect(jsonPath("$.data.type").value("document"))
                .andExpect(jsonPath("$.data.entry[0].resource.resourceType").value("Composition"))
                .andExpect(jsonPath("$.data.entry[0].resource.type.coding[0].code").value("371530004"))
                .andExpect(jsonPath("$.data.entry[1].resource.resourceType").value("Patient"))
                .andExpect(jsonPath("$.data.entry[1].resource.identifier[0].value").value(org.hamcrest.Matchers.startsWith("UHID-")));
        mvc.perform(get(BASE + "/care-contexts/" + ccId + "/fhir").with(reception(hospital))).andExpect(status().isForbidden());
    }

    @Test
    void hiuConsentLifecycleGatesExternalRecords() throws Exception {
        mockMode(hospital);
        String body = """
                {"purposeCode":"CAREMGT","hiTypes":["OPConsultation","DiagnosticReport"],"dateFrom":"%s","dateTo":"%s",
                 "eraseAfterDays":7,"reason":"Follow-up of outside treatment"}""".formatted(LocalDate.now().minusYears(1), LocalDate.now());
        // No linked ABHA: refused.
        mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(doctor(hospital)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ABHA_NOT_LINKED"));
        linked.add(patient);
        // Reception cannot request records.
        mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(reception(hospital)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        String created = mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(doctor(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.simulated").value(true))
                .andExpect(jsonPath("$.data.statusLabel").value("Waiting for the patient (simulated — mock)"))
                .andReturn().getResponse().getContentAsString();
        String consentId = JsonPath.read(created, "$.data.id");
        // Nothing to fetch before consent.
        mvc.perform(post(BASE + "/consents/" + consentId + "/fetch").with(doctor(hospital))).andExpect(jsonPath("$.code").value("CONSENT_NOT_GRANTED"));
        // Doctors cannot stand in for the patient; only the mock operator role can simulate.
        mvc.perform(post(BASE + "/consents/" + consentId + "/simulate").with(doctor(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"GRANT\"}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/consents/" + consentId + "/simulate").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"GRANT\"}"))
                .andExpect(jsonPath("$.data.status").value("GRANTED"))
                .andExpect(jsonPath("$.data.statusLabel").value("Granted (simulated — mock)"))
                .andExpect(jsonPath("$.data.artefacts[0].simulated").value(true));
        mvc.perform(post(BASE + "/consents/" + consentId + "/fetch").with(doctor(hospital))).andExpect(jsonPath("$.data.recordCount").value(2));
        // Fetching again does not duplicate.
        mvc.perform(post(BASE + "/consents/" + consentId + "/fetch").with(doctor(hospital))).andExpect(jsonPath("$.data.recordCount").value(2));
        String list = mvc.perform(get(BASE + "/patients/" + patient + "/external-records").with(doctor(hospital)))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].provenance").value("Source: ABDM — External Healthcare Provider"))
                .andExpect(jsonPath("$.data[0].sourceHipName").value("Mock External Hospital (synthetic)"))
                .andReturn().getResponse().getContentAsString();
        String recordId = JsonPath.read(list, "$.data[0].id");
        mvc.perform(get(BASE + "/external-records/" + recordId).with(doctor(hospital)))
                .andExpect(jsonPath("$.data.document.resourceType").value("Bundle"))
                .andExpect(jsonPath("$.data.document.meta.tag[0].code").value("MOCK"))
                .andExpect(jsonPath("$.data.summary.simulated").value(true));
        // Unauthorised users and other hospitals cannot read it.
        mvc.perform(get(BASE + "/external-records/" + recordId).with(reception(hospital))).andExpect(status().isForbidden());
        mockMode(otherHospital);
        mvc.perform(get(BASE + "/external-records/" + recordId).with(doctor(otherHospital))).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/patients/" + patient + "/external-records").with(doctor(otherHospital))).andExpect(jsonPath("$.data.length()").value(0));

        // Revocation erases content and closes access.
        mvc.perform(post(BASE + "/consents/" + consentId + "/simulate-revocation").with(admin(hospital))).andExpect(jsonPath("$.data.status").value("REVOKED"));
        mvc.perform(get(BASE + "/external-records/" + recordId).with(doctor(hospital))).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/patients/" + patient + "/external-records").with(doctor(hospital))).andExpect(jsonPath("$.data.length()").value(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM abdm_external_records WHERE id = ?::uuid AND content_cipher IS NULL AND status = 'PURGED'",
                Integer.class, recordId)).isEqualTo(1);

        // Expiry: a granted consent past its erase time is closed and its records erased.
        String second = JsonPath.read(mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(doctor(hospital))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(post(BASE + "/consents/" + second + "/simulate").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"GRANT\"}"));
        mvc.perform(post(BASE + "/consents/" + second + "/fetch").with(doctor(hospital))).andExpect(jsonPath("$.data.recordCount").value(2));
        jdbc.update("UPDATE abdm_consent_artefacts SET data_erase_at = now() - interval '1 second' WHERE consent_request_id = ?::uuid", second);
        mvc.perform(get(BASE + "/patients/" + patient + "/consents").with(doctor(hospital)))
                .andExpect(jsonPath("$.data[?(@.id=='" + second + "')].status").value("EXPIRED"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM abdm_external_records r JOIN abdm_consent_artefacts a ON a.id = r.artefact_id
                WHERE a.consent_request_id = ?::uuid AND r.content_cipher IS NOT NULL""", Integer.class, second)).isZero();

        // Denied and withdrawn requests.
        String third = JsonPath.read(mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(doctor(hospital))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(post(BASE + "/consents/" + third + "/cancel").with(doctor(hospital))).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(post(BASE + "/consents/" + third + "/simulate").with(admin(hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"GRANT\"}")).andExpect(jsonPath("$.code").value("CONSENT_NOT_PENDING"));
        // Invalid input.
        mvc.perform(post(BASE + "/patients/" + patient + "/consents").with(doctor(hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiTypes\":[\"Everything\"],\"reason\":\"Need everything\"}"))
                .andExpect(jsonPath("$.code").value("INVALID_HI_TYPES"));
    }
}

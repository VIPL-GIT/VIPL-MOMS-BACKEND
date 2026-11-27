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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.history.HistoryEvent;
import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.consumer.history.CrossHospitalAccess;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Phase 10: the patient timeline aggregator (healthcare-consumer-service) against real PostgreSQL, with the clinical
 * sources replaced by a stub. Checks hospital authorisation (own hospital, other hospitals only where the caller holds
 * the permission there), merged identities, merging of pages, partial failure, permissions and the patient app.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientTimelineIT {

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
    @MockitoBean InternalServiceClient services;
    @MockitoBean CrossHospitalAccess crossHospital;

    /** Paths requested from each source in the last call. */
    final Map<String, List<String>> calls = new ConcurrentHashMap<>();

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "doctor"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor clerk(UUID hospital) {
        return user(hospital, "healthcare.consumer.read", "healthcare.consumer.manage", "healthcare.consumer.create",
                "healthcare.consumer.update", "healthcare.consumer.merge", "patient.history.view");
    }

    String register(UUID hospital, String first) throws Exception {
        String mobile = "7" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
        String json = """
                {"patient":{"firstName":"%s","lastName":"Sharma","gender":"FEMALE","dateOfBirth":"1990-03-15",
                 "mobile":"%s","city":"Pune","state":"Maharashtra"},"registrationType":"OPD","confirmNotDuplicate":true}"""
                .formatted(first, mobile);
        String body = mvc.perform(post(BASE + "/patients").with(clerk(hospital)).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.patient.id");
    }

    String last(String service) {
        List<String> l = calls.get(service);
        return l.get(l.size() - 1);
    }

    static HistoryEvent event(String service, String key, String type, String category, UUID hospital, Instant at, boolean visible) {
        return new HistoryEvent(service + ":" + key, key, type, category, UUID.randomUUID(), "P", hospital, null, null,
                null, null, null, at, at, "DONE", service, "X", UUID.randomUUID(), type, visible);
    }

    /** Each source returns the given events (already newest first), or throws when listed in {@code failing}. */
    void sources(Map<String, List<HistoryEvent>> data, List<String> failing) {
        calls.clear();
        doAnswer(inv -> {
            String service = inv.getArgument(0);
            String path = inv.getArgument(1);
            if ("hospital-service".equals(service)) {
                UUID id = UUID.fromString(path.split("/")[5]);
                return Optional.of(new com.tattvamedha.moms.common.security.RemoteHospitalDirectory.HospitalScope(id, TENANT, "H",
                        id.equals(HOSPITAL_A) ? "City Hospital" : "North Hospital", "ACTIVE"));
            }
            calls.computeIfAbsent(service, k -> Collections.synchronizedList(new ArrayList<>())).add(path);
            if (failing.contains(service)) {
                throw new ExternalServiceException(service + " is currently unavailable.");
            }
            List<HistoryEvent> ev = data.getOrDefault(service, List.of());
            return Optional.of(ApiResponse.ok(new HistoryPage(ev, null, List.of())));
        }).when(services).getOptional(anyString(), anyString(), any(), any(), any());
    }

    @Test
    void timelineMergesSourcesNewestFirstAndOnlyIncludesAuthorisedHospitals() throws Exception {
        String patient = register(HOSPITAL_A, "Asha");
        mvc.perform(post(BASE + "/patients/register-existing").with(clerk(HOSPITAL_B)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + patient + "\",\"registrationType\":\"OPD\"}")).andExpect(status().isCreated());
        Instant t = Instant.parse("2026-11-13T05:00:00Z");
        sources(Map.of(
                "appointment-service", List.of(event("appointment-service", "BOOKED:1", "APPOINTMENT_BOOKED", "APPOINTMENT", HOSPITAL_A, t.minusSeconds(86_400), true)),
                "treatment-service", List.of(
                        event("treatment-service", "ENCOUNTER_COMPLETED:1", "ENCOUNTER_COMPLETED", "CONSULTATION", HOSPITAL_A, t.plusSeconds(3600), true),
                        event("treatment-service", "PRESCRIPTION:1", "PRESCRIPTION_ISSUED", "PRESCRIPTION", HOSPITAL_A, t.plusSeconds(1800), true)),
                "laboratory-service", List.of(event("laboratory-service", "VERIFIED:1", "LAB_RESULT_VERIFIED", "INVESTIGATION", HOSPITAL_A, t.plusSeconds(172_800), true))),
                List.of());

        // Hospital B not authorised for this user: only A is asked for, and B is counted (not named).
        when(crossHospital.allowed(any(), eq(HOSPITAL_B), eq("patient.history.view"))).thenReturn(false);
        String body = mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hospitalIds.length()").value(1))
                .andExpect(jsonPath("$.data.otherHospitalsNotShown").value(1))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("City Hospital"))
                .andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(body, "$.data.events[*].eventType");
        assertThat(types).containsExactly("LAB_RESULT_VERIFIED", "ENCOUNTER_COMPLETED", "PRESCRIPTION_ISSUED", "APPOINTMENT_BOOKED");
        assertThat(calls.keySet()).hasSize(8); // one call per clinical source
        assertThat(last("treatment-service")).startsWith("/api/v1/treatments/internal/history/events")
                .contains("patientId=" + patient).contains("hospitalId=" + HOSPITAL_A).doesNotContain(HOSPITAL_B.toString())
                .doesNotContain("patientAudience");

        // With the permission held in hospital B as well, both hospitals are included.
        when(crossHospital.allowed(any(), eq(HOSPITAL_B), eq("patient.history.view"))).thenReturn(true);
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hospitalIds.length()").value(2))
                .andExpect(jsonPath("$.data.otherHospitalsNotShown").value(0));
        assertThat(last("laboratory-service")).contains("hospitalId=" + HOSPITAL_B);
        // A hospital filter outside the authorised set is refused.
        when(crossHospital.allowed(any(), eq(HOSPITAL_B), eq("patient.history.view"))).thenReturn(false);
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline?hospitalId=" + HOSPITAL_B).with(clerk(HOSPITAL_A)))
                .andExpect(status().isForbidden());

        // Page size and cursor: 2 per page; a cursor is returned while more events exist.
        String first = mvc.perform(get(BASE + "/patients/" + patient + "/timeline?size=2").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.events.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.data.nextCursor");
        assertThat(cursor).isNotBlank();
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline?size=2&cursor=" + cursor).with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk());
        assertThat(last("billing-service")).contains("cursor=" + cursor);
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline?cursor=@@").with(clerk(HOSPITAL_A)))
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));

        // Categories and dates are passed to every source.
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline?categories=PRESCRIPTION,bogus&from=2026-11-01&to=2026-11-30")
                .with(clerk(HOSPITAL_A))).andExpect(status().isOk());
        assertThat(last("pharmacy-service")).contains("categories=PRESCRIPTION").contains("from=").contains("to=")
                .doesNotContain("bogus");
    }

    @Test
    void aFailingSourceIsReportedAndTheRestIsShown() throws Exception {
        String patient = register(HOSPITAL_A, "Meena");
        Instant t = Instant.now();
        sources(Map.of("treatment-service", List.of(event("treatment-service", "ENCOUNTER:1", "ENCOUNTER_STARTED", "CONSULTATION", HOSPITAL_A, t, true))),
                List.of("billing-service"));
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(clerk(HOSPITAL_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.events.length()").value(1))
                .andExpect(jsonPath("$.data.unavailable[0]").value("Billing"));
    }

    @Test
    void mergedRecordsArePartOfTheSurvivorsHistory() throws Exception {
        String keeper = register(HOSPITAL_A, "Lata");
        String duplicate = register(HOSPITAL_A, "Lata D");
        mvc.perform(post(BASE + "/patients/" + duplicate + "/merge").with(clerk(HOSPITAL_A)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"survivorPatientId\":\"" + keeper + "\",\"reason\":\"Same person\"}")).andExpect(status().isOk());
        sources(Map.of(), List.of());
        mvc.perform(get(BASE + "/patients/" + keeper + "/timeline").with(clerk(HOSPITAL_A))).andExpect(status().isOk());
        assertThat(last("records-service")).contains("patientId=" + keeper).contains("patientId=" + duplicate);
    }

    @Test
    void permissionsScopeAndPatientApp() throws Exception {
        String patient = register(HOSPITAL_A, "Kavya");
        sources(Map.of(), List.of());
        // No patient.history.view.
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(user(HOSPITAL_A, "healthcare.consumer.read")))
                .andExpect(status().isForbidden());
        // Not registered at the caller's hospital.
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(clerk(HOSPITAL_B)))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/patients/" + UUID.randomUUID() + "/timeline").with(clerk(HOSPITAL_A)))
                .andExpect(status().isNotFound());
        // Viewing is audited.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like ? and payload::text like ?",
                Integer.class, "%PATIENT_HISTORY_VIEWED%", "%" + patient + "%")).isZero();
        mvc.perform(get(BASE + "/patients/" + patient + "/timeline").with(clerk(HOSPITAL_A))).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like ? and payload::text like ?",
                Integer.class, "%PATIENT_HISTORY_VIEWED%", "%" + patient + "%")).isEqualTo(1);

        // Patient app: only a linked patient, only patient-appropriate events, every hospital of the organisation.
        UUID appUser = UUID.randomUUID();
        var app = jwt().jwt(j -> j.subject(appUser.toString()).claim("username", "asha.app"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("patient.self.read")));
        mvc.perform(get(BASE + "/me/patients/" + patient + "/timeline").with(app)).andExpect(status().isNotFound());
        jdbc.update("""
                INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method,
                  linked_at, created_at, updated_at, version)
                VALUES (?, ?, ?::uuid, ?, 'SELF', 'ACTIVE', 'MOBILE_OTP', now(), now(), now(), 0)""", UUID.randomUUID(), TENANT, patient, appUser);
        mvc.perform(get(BASE + "/me/patients/" + patient + "/timeline").with(app)).andExpect(status().isOk());
        assertThat(last("treatment-service")).contains("patientAudience=true").contains("hospitalId=" + HOSPITAL_A);
    }
}

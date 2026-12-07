package com.tattvamedha.moms.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tattvamedha.moms.common.entitlement.EntitlementService;
import com.tattvamedha.moms.common.entitlement.Entitlements;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.reporting.overview.DelegatedClient;
import com.tattvamedha.moms.reporting.overview.DelegatedClient.Caller;
import com.tattvamedha.moms.reporting.overview.StatsSource;
import com.tattvamedha.moms.reporting.overview.StatsSource.Source;
import com.tattvamedha.moms.reporting.overview.StatsSource.Stats;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Role-based dashboard end to end inside reporting-service: real security, scope and widget selection; the
 * owning services are mocked at the client boundary (what they would answer for this caller).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class DashboardOverviewIT {

    static final UUID TENANT = UUID.randomUUID();
    static final UUID OTHER_TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();
    static final UUID STAFF = UUID.randomUUID();
    static final String PATH = "/api/v1/dashboard/overview";

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.security.jwt-secret", () -> TEST_SECRET);
        // Real production rules here: RS256 user tokens only (the shared key is for internal service tokens).
        r.add("moms.security.jwt.legacy-user-hs256", () -> "false");
        r.add("moms.security.jwt.public-jwks", () -> new com.nimbusds.jose.jwk.JWKSet(SIGNING.toPublicJWK()).toString());
        r.add("moms.security.jwt.jwks-uri", () -> "");
    }

    /** Test-only values for this test context (not real secrets). */
    static final String TEST_SECRET = "dashboard-it-signing-key-not-a-real-secret-0123456789";
    static final com.nimbusds.jose.jwk.RSAKey SIGNING;

    static {
        try {
            SIGNING = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("it-key").generate();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    static String sign(boolean rs256, String audience, String tokenType, UUID hospital, UUID staffId, String... authorities) {
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
                .issuer("moms-auth-service").audience(List.of(audience)).subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
                .claim("organizationId", TENANT.toString()).claim("username", "qa-doctor").claim("authorities", List.of(authorities));
        if (hospital != null) {
            claims.claim("hospitalId", hospital.toString());
        }
        if (staffId != null) {
            claims.claim("staffId", staffId.toString());
        }
        if (tokenType != null) {
            claims.claim("tokenType", tokenType);
        }
        org.springframework.security.oauth2.jwt.NimbusJwtEncoder encoder;
        org.springframework.security.oauth2.jwt.JwsHeader header;
        if (rs256) {
            encoder = new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(
                    new com.nimbusds.jose.jwk.source.ImmutableJWKSet<>(new com.nimbusds.jose.jwk.JWKSet(SIGNING)));
            header = org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build();
        } else {
            var key = new javax.crypto.spec.SecretKeySpec(TEST_SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256");
            encoder = new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key));
            header = org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build();
        }
        return "Bearer " + encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    /** A real RS256 user token, as auth-service issues them, so the forwarded Authorization header can be checked. */
    static String bearer(UUID hospital, UUID staffId, String... authorities) {
        return sign(true, "moms-platform", null, hospital, staffId, authorities);
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DelegatedClient api;

    @MockitoBean
    StatsSource stats;

    @MockitoBean
    EntitlementService entitlements;

    @MockitoBean
    HospitalDirectory directory;

    @MockitoBean
    com.tattvamedha.moms.common.client.InternalServiceClient internal;

    @BeforeEach
    void setUp() {
        when(entitlements.get(any())).thenReturn(new Entitlements(TENANT, true, "ACTIVE", "ENFORCE", null, null,
                Set.of("ADVANCED_ANALYTICS"), true));
        when(directory.tenantOf(HOSPITAL)).thenReturn(Optional.of(TENANT));
        when(directory.tenantOf(HOSPITAL_B)).thenReturn(Optional.of(TENANT));
    }

    JwtRequestPostProcessor staff(UUID hospital, UUID staffId, String... authorities) {
        return jwt().jwt(j -> {
                    j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString()).claim("username", "qa-user");
                    if (hospital != null) {
                        j.claim("hospitalId", hospital.toString());
                    }
                    if (staffId != null) {
                        j.claim("staffId", staffId.toString());
                    }
                })
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static Map<String, Object> page(long total, List<Map<String, Object>> rows) {
        return Map.of("content", rows, "totalElements", total);
    }

    static Stats fresh(Map<String, Object> values) {
        return new Stats(values, null, false);
    }

    // ------------------------------------------------------------------ doctor

    @Test
    void doctorGetsOwnWorklistsAsThemselvesAndAPartialAnswerWhenOneSourceFails() throws Exception {
        when(api.get(any(), eq("appointment-service"), eq("/api/v1/appointments/appointments"), anyMap())).thenReturn(page(3, List.of(
                Map.of("id", "a1", "patientName", "QA Ravi", "patientUhid", "UH1", "status", "CHECKED_IN", "tokenNumber", 2, "startTime", "09:30",
                        "patientMobile", "9000000011"),
                Map.of("id", "a2", "patientName", "QA Meera", "patientUhid", "UH2", "status", "IN_CONSULTATION", "tokenNumber", 1, "startTime", "09:00"),
                Map.of("id", "a3", "patientName", "QA Aarav", "patientUhid", "UH3", "status", "COMPLETED", "tokenNumber", 3, "startTime", "08:30"))));
        when(api.get(any(), eq("admission-service"), eq("/api/v1/admissions/admissions"), anyMap())).thenReturn(page(4, List.of(
                Map.of("id", "ad1", "patientName", "QA Ward", "patientUhid", "UH9", "admissionNumber", "ADM-1", "wardName", "General",
                        "currentBedNumber", "4", "provisionalDiagnosis", "should never leave the service"))));
        when(api.get(any(), eq("admission-service"), eq("/api/v1/admissions/admissions/rounds/awaiting-my-confirmation"), isNull())).thenReturn(List.of());
        when(api.get(any(), eq("treatment-service"), eq("/api/v1/treatments/consultations"), anyMap())).thenReturn(List.of(
                Map.of("id", "c1", "patientName", "QA Ward", "requestingDoctorName", "QA Doctor Two", "priority", "URGENT",
                        "status", "REQUESTED", "overdue", true, "clinicalContext", "never shown")));
        when(api.get(any(), eq("treatment-service"), eq("/api/v1/treatments/encounters"), anyMap()))
                .thenThrow(new DelegatedClient.SourceException(0, "down"));

        String token = bearer(HOSPITAL, STAFF, "appointment.consult", "appointment.read", "treatment.encounter.manage", "admission.read", "treatment.read");
        MvcResult r = mvc.perform(get(PATH).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.data.version").value("1"))
                .andExpect(jsonPath("$.data.context.level").value("HOSPITAL"))
                .andExpect(jsonPath("$.data.context.workspace").value("DOCTOR"))
                .andExpect(jsonPath("$.data.context.workspaces.length()").value(1))
                .andExpect(jsonPath("$.data.context.hospitalId").value(HOSPITAL.toString()))
                .andExpect(jsonPath("$.data.partial").value(true))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.waiting')].data.total").value(2))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.waiting')].data.rows[0].primary").value("QA Meera"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.inpatients')].data.total").value(4))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.inpatients')].data.rows[0].meta").value("UH9 · General · Bed 4"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.consultations')].data.overdue").value(1))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.openEncounters')].status").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='doctor.openEncounters')].data.value").isEmpty())
                .andExpect(jsonPath("$.data.widgets[?(@.id=~/ops\\..*/)]").isEmpty())
                .andExpect(jsonPath("$.data.quickActions[?(@.actionKey=='MY_OPD_QUEUE')]").isNotEmpty())
                .andExpect(jsonPath("$.data.quickActions[?(@.actionKey=='REGISTER_PATIENT')]").isEmpty())
                .andReturn();
        String body = r.getResponse().getContentAsString();
        assertThat(body).doesNotContain("9000000011").doesNotContain("should never leave").doesNotContain("never shown");

        // Lists were asked for as the doctor (own token, validated hospital), for the doctor's own staff record.
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        @SuppressWarnings({"rawtypes", "unchecked"})
        ArgumentCaptor<Map> query = ArgumentCaptor.forClass(Map.class);
        verify(api).get(caller.capture(), eq("appointment-service"), eq("/api/v1/appointments/appointments"), query.capture());
        assertThat(caller.getValue().authorization()).isEqualTo(token);
        assertThat(caller.getValue().hospitalId()).isEqualTo(HOSPITAL);
        assertThat(query.getValue().get("doctorId")).isEqualTo(STAFF.toString());
        verify(stats, never()).get(any(), any(), eq(Source.FINANCE), any(), any());
    }

    @Test
    void doctorWorkspaceNeedsALinkedStaffRecord() throws Exception {
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "appointment.consult", "appointment.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.context.staffLinked").value(false))
                .andExpect(jsonPath("$.data.context.workspaces[?(@.key=='DOCTOR')]").isEmpty());
    }

    // ------------------------------------------------------------------ workspace and scope

    @Test
    void aWorkspaceCanOnlyBeChosenFromThoseThePermissionsOpen() throws Exception {
        mvc.perform(get(PATH).param("workspace", "finance").with(staff(HOSPITAL, null, "laboratory.read")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WORKSPACE_NOT_AVAILABLE"));
        mvc.perform(get(PATH).param("workspace", "superuser").with(staff(HOSPITAL, null, "laboratory.read")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_WORKSPACE"));
        mvc.perform(get(PATH).param("date", java.time.LocalDate.now().plusDays(3).toString()).with(staff(HOSPITAL, null, "laboratory.read")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_DATE"));
        mvc.perform(get(PATH).header("X-Hospital-Id", "not-a-uuid").with(staff(HOSPITAL, null, "laboratory.read")))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_HOSPITAL"));
    }

    @Test
    void anotherHospitalIsRefusedWithoutAnAssignmentThere() throws Exception {
        mvc.perform(get(PATH).header("X-Hospital-Id", HOSPITAL_B.toString()).with(staff(HOSPITAL, null, "reports.dashboard.read")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("HOSPITAL_ACCESS_VIOLATION"));
        verify(stats, never()).get(any(), eq(HOSPITAL_B), any(), any(), any());
    }

    @Test
    void anOrganisationUserCannotOpenAnotherOrganisationsHospital() throws Exception {
        UUID foreign = UUID.randomUUID();
        when(directory.tenantOf(foreign)).thenReturn(Optional.of(OTHER_TENANT));
        mvc.perform(get(PATH).header("X-Hospital-Id", foreign.toString()).with(staff(null, null, "hospital.read", "reports.dashboard.read")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("TENANT_ACCESS_VIOLATION"));
    }

    // ------------------------------------------------------------------ hospital operations, finance gating, subscription

    @Test
    void hospitalAdministratorSeesOperationsButNoMoneyWithoutAFinancePermission() throws Exception {
        when(stats.get(eq(TENANT), eq(HOSPITAL), any(), any(), any())).thenReturn(fresh(Map.ofEntries(
                Map.entry("appointmentsToday", 12), Map.entry("cancelledToday", 2), Map.entry("pendingPaymentToday", 1),
                Map.entry("completedToday", 4), Map.entry("activeAdmissions", 7), Map.entry("totalBeds", 20), Map.entry("occupiedBeds", 7),
                Map.entry("bedsReady", 0), Map.entry("bedsCleaning", 3), Map.entry("admissionsToday", 2), Map.entry("dischargesToday", 1),
                Map.entry("collectedToday", 99999))));
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "reports.dashboard.read", "appointment.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.context.workspace").value("HOSPITAL_OPERATIONS"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.appointments')].data.value").value(9))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.bedsReady')].data.note").value("35% occupied (7 of 20)"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.alerts')].data.items[0].level").value("CRITICAL"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.finance')]").isEmpty())
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.appointments')].viewAllKey").value("APPOINTMENTS"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.lab')]").isNotEmpty())
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.lab' && @.viewAllKey=='LAB_WORKLIST')]").isEmpty());
        verify(stats, never()).get(any(), any(), eq(Source.FINANCE), any(), any());
    }

    @Test
    void analyticsWidgetsFollowTheSubscription() throws Exception {
        when(entitlements.get(any())).thenReturn(new Entitlements(TENANT, true, "ACTIVE", "ENFORCE", null, null, Set.of("BILLING"), true));
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "reports.dashboard.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.widgets[?(@.id=='ops.notIncluded')].status").value("NOT_INCLUDED"))
                .andExpect(jsonPath("$.data.widgets.length()").value(1));
        verify(stats, never()).get(any(), any(), any(), any(), any());
    }

    @Test
    void staleFiguresAreLabelledWithTheirTime() throws Exception {
        Instant at = Instant.parse("2026-12-06T03:00:00Z");
        when(stats.get(eq(TENANT), eq(HOSPITAL), eq(Source.LABORATORY), any(), any())).thenReturn(new Stats(Map.of("pendingCollection", 5), at, true));
        when(api.get(any(), eq("laboratory-service"), any(), anyMap())).thenReturn(page(0, List.of()));
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "laboratory.read", "laboratory.sample.collect")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.context.workspace").value("LABORATORY"))
                .andExpect(jsonPath("$.data.partial").value(true))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.collect')].status").value("STALE"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.collect')].asOf").value("2026-12-06T03:00:00Z"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.worklist')].title").value("Samples to collect"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.worklist')].data.total").value(0))
                .andExpect(jsonPath("$.data.quickActions[?(@.actionKey=='BILLING_REPORTS')]").isEmpty());
    }

    @Test
    void aRefusalByTheOwningServiceIsShownAsNoPermissionNotAsZero() throws Exception {
        when(stats.get(any(), any(), any(), any(), any())).thenReturn(fresh(Map.of()));
        when(api.get(any(), eq("laboratory-service"), any(), anyMap())).thenThrow(new DelegatedClient.SourceException(403, "no"));
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "laboratory.read", "laboratory.result.verify")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.worklist')].title").value("Results to verify"))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='lab.worklist')].status").value("NO_PERMISSION"));
    }

    // ------------------------------------------------------------------ organisation

    @Test
    void organisationDashboardComparesOnlyItsOwnHospitalsAndSaysWhenOneDidNotAnswer() throws Exception {
        when(api.get(any(), eq("hospital-service"), eq("/api/v1/hospitals"), anyMap())).thenReturn(page(2, List.of(
                Map.of("id", HOSPITAL.toString(), "hospitalName", "Medispring Hyderabad", "status", "ACTIVE"),
                Map.of("id", HOSPITAL_B.toString(), "hospitalName", "Medispring Kukatpally", "status", "ACTIVE"))));
        when(stats.get(eq(TENANT), eq(HOSPITAL), any(), any(), any())).thenReturn(fresh(Map.of(
                "appointmentsToday", 10, "cancelledToday", 1, "completedToday", 3, "activeAdmissions", 5, "bedsReady", 2,
                "occupiedBeds", 5, "totalBeds", 10)));
        when(stats.get(eq(TENANT), eq(HOSPITAL_B), any(), any(), any())).thenThrow(new DelegatedClient.SourceException(0, "down"));
        mvc.perform(get(PATH).with(staff(null, null, "hospital.read", "reports.dashboard.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.context.level").value("ORGANISATION"))
                .andExpect(jsonPath("$.data.context.canChooseHospital").value(true))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='org.hospitals')].data.value").value(2))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='org.appointments')].data.value").value(9))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='org.appointments')].data.note").value("1 of 2 hospitals did not answer; totals leave them out."))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='org.compare')].data.rows[1].cells.unavailable").value(true))
                .andExpect(jsonPath("$.data.widgets[?(@.id=='org.collected')]").isEmpty());
    }

    @Test
    void aPersonWithNoDashboardPermissionsGetsAnEmptyButValidAnswer() throws Exception {
        mvc.perform(get(PATH).with(staff(HOSPITAL, null, "profile.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.context.workspace").doesNotExist())
                .andExpect(jsonPath("$.data.widgets.length()").value(0))
                .andExpect(jsonPath("$.data.quickActions.length()").value(0));
    }

    @Test
    void theOlderOperationsDashboardNoLongerSendsRevenueWithoutAFinancePermission() throws Exception {
        mvc.perform(get("/api/v1/reports/dashboard").with(staff(HOSPITAL, null, "reports.dashboard.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.opd").exists())
                .andExpect(jsonPath("$.data.sections.finance").doesNotExist());
        mvc.perform(get("/api/v1/reports/dashboard").with(staff(HOSPITAL, null, "reports.dashboard.read", "finance.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.finance").exists());
    }

    @Test
    void userTokensSignedWithTheSharedKeyAreRefusedAndServiceTokensMayCarryOnlyTheInternalAuthority() throws Exception {
        // A user token made with the shared service key (what a compromised service could forge) is refused.
        mvc.perform(get(PATH).header("Authorization", sign(false, "moms-platform", null, HOSPITAL, STAFF, "reports.dashboard.read")))
                .andExpect(status().isUnauthorized());
        // So is a "service" token from the shared key that tries to carry a real permission.
        mvc.perform(get(PATH).header("Authorization", sign(false, "moms-platform", "SERVICE", HOSPITAL, null, "reports.dashboard.read")))
                .andExpect(status().isUnauthorized());
        // A token for another audience is refused even when correctly signed.
        mvc.perform(get(PATH).header("Authorization", sign(true, "someone-else", null, HOSPITAL, STAFF, "reports.dashboard.read")))
                .andExpect(status().isUnauthorized());
        // The same user token signed by auth-service's key is accepted.
        when(stats.get(any(), any(), any(), any(), any())).thenReturn(fresh(Map.of()));
        mvc.perform(get(PATH).header("Authorization", sign(true, "moms-platform", null, HOSPITAL, STAFF, "reports.dashboard.read")))
                .andExpect(status().isOk());
    }

    @Test
    void anonymousCallsAreRefused() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }
}

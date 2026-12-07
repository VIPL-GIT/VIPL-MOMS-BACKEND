package com.tattvamedha.moms.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.authz.EffectivePermissionResolver;
import com.tattvamedha.moms.auth.authz.HospitalTenantLookup;
import com.tattvamedha.moms.auth.authz.PolicyStore;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Dynamic RBAC end to end against PostgreSQL: platform defaults, organisation and hospital overrides,
 * delegation, protected permissions, multiple roles and hospitals, revocation without a new token, privilege
 * escalation safeguards, previews, resets and history.
 *
 * <p>Access tokens in this test deliberately carry an EMPTY authorities claim: every permission comes from the
 * current policy in the database.
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccessPolicyIT {

    static final Map<UUID, UUID> HOSPITAL_OWNERS = new ConcurrentHashMap<>();

    @TestConfiguration
    static class Hospitals {
        @Bean
        @Primary
        HospitalTenantLookup testHospitalTenantLookup() {
            return hospitalId -> Optional.ofNullable(HOSPITAL_OWNERS.get(hospitalId));
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("AUTH_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("moms.services.notification.enabled", () -> "false");
        registry.add("moms.authz.redis.enabled", () -> "false");
    }

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired EffectivePermissionResolver resolver;
    @Autowired PolicyStore store;

    UUID tenantA, tenantB, hospitalA1, hospitalA2, hospitalB1;
    UUID receptionRole;
    String prime, tenantAdminA, tenantAdminB, hospitalAdminA1, hospitalAdminA2;
    UUID primeId, tenantAdminAId, hospitalAdminA1Id, receptionistA1, receptionistA2, receptionistB1;

    @BeforeEach
    void setUp() throws Exception {
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        hospitalA1 = UUID.randomUUID();
        hospitalA2 = UUID.randomUUID();
        hospitalB1 = UUID.randomUUID();
        HOSPITAL_OWNERS.put(hospitalA1, tenantA);
        HOSPITAL_OWNERS.put(hospitalA2, tenantA);
        HOSPITAL_OWNERS.put(hospitalB1, tenantB);

        primeId = UUID.fromString(jdbc.queryForObject(
                "SELECT id::text FROM auth_user_accounts WHERE prime_super_admin LIMIT 1", String.class));
        prime = token(primeId, null, null, true);

        tenantAdminAId = user(tenantA, null);
        assign(tenantAdminAId, roleId("TENANT_SUPER_ADMIN"), tenantA, null, null, null);
        tenantAdminA = token(tenantAdminAId, tenantA, null, false);
        UUID tb = user(tenantB, null);
        assign(tb, roleId("TENANT_SUPER_ADMIN"), tenantB, null, null, null);
        tenantAdminB = token(tb, tenantB, null, false);

        hospitalAdminA1Id = user(tenantA, hospitalA1);
        assign(hospitalAdminA1Id, roleId("HOSPITAL_SUPER_ADMIN"), tenantA, hospitalA1, null, null);
        hospitalAdminA1 = token(hospitalAdminA1Id, tenantA, hospitalA1, false);
        UUID ha2 = user(tenantA, hospitalA2);
        assign(ha2, roleId("HOSPITAL_SUPER_ADMIN"), tenantA, hospitalA2, null, null);
        hospitalAdminA2 = token(ha2, tenantA, hospitalA2, false);

        // A fresh "receptionist" role whose platform defaults are set through the API below.
        receptionRole = UUID.randomUUID();
        jdbc.update("INSERT INTO auth_roles (id, code, name, system_defined, status, created_at, updated_at, version) "
                + "VALUES (?, ?, 'IT receptionist', false, 'ACTIVE', now(), now(), 0)", receptionRole,
                "ITR_" + receptionRole.toString().substring(0, 8).toUpperCase());
        JsonNode set = send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "PLATFORM",
                "reason", "IT defaults", "changes", List.of(
                        change("appointment.read", "ALLOW"), change("appointment.book", "ALLOW"),
                        change("appointment.cancel", "DENY"), change("healthcare.consumer.read", "ALLOW"))),
                prime, 200);
        assertThat(set.path("changed").asInt()).isEqualTo(4);

        receptionistA1 = user(tenantA, hospitalA1);
        assign(receptionistA1, receptionRole, tenantA, hospitalA1, null, null);
        receptionistA2 = user(tenantA, hospitalA2);
        assign(receptionistA2, receptionRole, tenantA, hospitalA2, null, null);
        receptionistB1 = user(tenantB, hospitalB1);
        assign(receptionistB1, receptionRole, tenantB, hospitalB1, null, null);
    }

    @Test
    void briefExampleTenantAllowHospitalInheritHospitalDenyOtherTenantDefaults() throws Exception {
        assertThat(permissions(receptionistA1, null)).contains("appointment.book").doesNotContain("appointment.cancel");

        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "TENANT", "tenantId", tenantA,
                "reason", "Front desk may cancel", "changes", List.of(change("appointment.cancel", "ALLOW"))),
                tenantAdminA, 200);
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA2, "reason", "Cancellations go through the help desk here",
                "changes", List.of(change("appointment.cancel", "DENY"))), hospitalAdminA2, 200);

        assertThat(permissions(receptionistA1, null)).contains("appointment.cancel");      // tenant ALLOW, A1 inherits
        assertThat(permissions(receptionistA2, null)).doesNotContain("appointment.cancel"); // hospital DENY
        assertThat(permissions(receptionistB1, null)).doesNotContain("appointment.cancel"); // tenant B: platform default

        JsonNode a1 = send("GET", "/api/v1/access/policy?scope=HOSPITAL&hospitalId=" + hospitalA1 + "&roleId=" + receptionRole,
                null, hospitalAdminA1, 200);
        JsonNode entry = entry(a1, "appointment.cancel");
        assertThat(entry.path("value").asText()).isEqualTo("INHERIT");
        assertThat(entry.path("inheritedValue").asText()).isEqualTo("ALLOW");
        assertThat(entry.path("origin").asText()).isEqualTo("TENANT");
        assertThat(entry.path("effective").asBoolean()).isTrue();
        assertThat(entry.path("displayName").asText()).isEqualTo("Cancel appointments");

        // Scope isolation: other organisations and other hospitals cannot be changed.
        JsonNode cross = send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "TENANT",
                "tenantId", tenantA, "changes", List.of(change("appointment.book", "DENY"))), tenantAdminB, 403);
        assertThat(cross.path("detail").asText()).isEqualTo("You can only manage permissions within your assigned tenant.");
        JsonNode otherHospital = send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA1, "changes", List.of(change("appointment.book", "DENY"))), hospitalAdminA2, 403);
        assertThat(otherHospital.path("detail").asText())
                .isEqualTo("You do not have permission to change settings for this hospital.");
        send("GET", "/api/v1/access/policy?scope=HOSPITAL&hospitalId=" + hospitalA1 + "&roleId=" + receptionRole,
                null, tenantAdminB, 403);
        JsonNode platform = send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "PLATFORM",
                "changes", List.of(change("appointment.book", "DENY"))), tenantAdminA, 403);
        assertThat(platform.path("detail").asText())
                .isEqualTo("This permission can only be managed by the Platform Administrator.");
    }

    @Test
    void protectedAndUndelegatedPermissionsCannotBeGrantedBelowThePlatform() throws Exception {
        JsonNode p = send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "TENANT",
                "tenantId", tenantA, "changes", List.of(change("platform.user.manage", "ALLOW"))), tenantAdminA, 403);
        assertThat(p.path("detail").asText()).isEqualTo("The selected permission is protected and cannot be delegated.");
        // Identity administration is not delegated for granting (only the platform may hand it out) ...
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "TENANT", "tenantId", tenantA,
                "changes", List.of(change("hospital.user.create", "ALLOW"))), tenantAdminA, 403);
        // ... and an organisation-level permission is not decided per hospital.
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA1, "changes", List.of(change("medicine.manage", "ALLOW"))), hospitalAdminA1, 403);
        // A role locked by the platform cannot be changed by organisations.
        send("PUT", "/api/v1/access/policy", Map.of("roleId", roleId("TENANT_SUPER_ADMIN"), "scope", "TENANT",
                "tenantId", tenantA, "changes", List.of(change("billing.read", "DENY"))), tenantAdminA, 403);
        // "All roles" restrictions may only deny.
        send("PUT", "/api/v1/access/policy", Map.of("scope", "HOSPITAL", "hospitalId", hospitalA1,
                "changes", List.of(change("appointment.book", "ALLOW"))), hospitalAdminA1, 403);
        assertThat(count("SELECT COUNT(*) FROM auth_role_permission_overrides WHERE tenant_id = ?", tenantA)).isZero();
    }

    @Test
    void platformDelegationLimitsTenantsAndTenantsCanOnlyNarrowItForHospitals() throws Exception {
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "TENANT", "tenantId", tenantA,
                "changes", List.of(change("appointment.cancel", "ALLOW"))), tenantAdminA, 200);
        assertThat(permissions(receptionistA1, null)).contains("appointment.cancel");
        try {
            // The platform withdraws the right to grant this permission: the existing override stops applying.
            send("PUT", "/api/v1/access/delegation", Map.of("scope", "PLATFORM", "reason", "IT", "rules", List.of(
                    Map.of("permissionCode", "appointment.cancel", "targetScope", "TENANT", "allowGrant", false,
                            "allowDeny", true))), prime, 200);
            assertThat(permissions(receptionistA1, null)).doesNotContain("appointment.cancel");
            // Organisations cannot change platform rules.
            send("PUT", "/api/v1/access/delegation", Map.of("scope", "PLATFORM", "rules", List.of(
                    Map.of("permissionCode", "appointment.cancel", "targetScope", "TENANT", "allowGrant", true,
                            "allowDeny", true))), tenantAdminA, 403);
        } finally {
            send("PUT", "/api/v1/access/delegation", Map.of("scope", "PLATFORM", "rules", List.of(
                    Map.of("permissionCode", "appointment.cancel", "targetScope", "TENANT", "allowGrant", true,
                            "allowDeny", true))), prime, 200);
        }
        // The organisation lets its hospitals restrict, but no longer grant, appointment.reschedule.
        send("PUT", "/api/v1/access/delegation", Map.of("scope", "TENANT", "tenantId", tenantA, "rules", List.of(
                Map.of("permissionCode", "appointment.reschedule", "targetScope", "HOSPITAL", "allowGrant", false,
                        "allowDeny", true))), tenantAdminA, 200);
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA1, "changes", List.of(change("appointment.reschedule", "ALLOW"))), hospitalAdminA1, 403);
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA2, "changes", List.of(change("appointment.read", "DENY"))), hospitalAdminA2, 200);
        // Organisation limits can never exceed the platform's.
        send("PUT", "/api/v1/access/delegation", Map.of("scope", "TENANT", "tenantId", tenantA, "rules", List.of(
                Map.of("permissionCode", "hospital.user.create", "targetScope", "HOSPITAL", "allowGrant", true,
                        "allowDeny", true))), tenantAdminA, 403);
        // ... nor apply to another organisation.
        send("PUT", "/api/v1/access/delegation", Map.of("scope", "TENANT", "tenantId", tenantA, "rules", List.of(
                Map.of("permissionCode", "appointment.book", "targetScope", "HOSPITAL", "allowGrant", false,
                        "allowDeny", false))), tenantAdminB, 403);
    }

    @Test
    void revokedPermissionStopsWorkingWithTheSameAccessToken() throws Exception {
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "PLATFORM",
                "changes", List.of(change("auth.role.view", "ALLOW"))), prime, 200);
        String token = token(receptionistA1, tenantA, hospitalA1, false);
        HttpResponse<String> ok = raw("GET", "/api/v1/rbac/roles", null, token, null);
        assertThat(ok.statusCode()).isEqualTo(200);
        String stamp = ok.headers().firstValue("X-Authz-Stamp").orElseThrow();

        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "PLATFORM",
                "changes", List.of(change("auth.role.view", "INHERIT"))), prime, 200);
        HttpResponse<String> denied = raw("GET", "/api/v1/rbac/roles", null, token, stamp);
        assertThat(denied.statusCode()).isEqualTo(403);
        JsonNode body = json.readTree(denied.body());
        assertThat(body.path("code").asText()).isEqualTo("ACCESS_CHANGED");
        assertThat(body.path("detail").asText()).isEqualTo("Your access permissions have changed. Please refresh this page.");
        assertThat(denied.headers().firstValue("X-Authz-Stamp").orElseThrow()).isNotEqualTo(stamp);

        // Revoking the role assignment, or suspending the account, also takes effect at once.
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "PLATFORM",
                "changes", List.of(change("auth.role.view", "ALLOW"))), prime, 200);
        assertThat(raw("GET", "/api/v1/rbac/roles", null, token, null).statusCode()).isEqualTo(200);
        jdbc.update("UPDATE auth_user_role_assignments SET status = 'REVOKED', revoked_at = now() WHERE user_account_id = ?",
                receptionistA1);
        assertThat(raw("GET", "/api/v1/rbac/roles", null, token, null).statusCode()).isEqualTo(403);
        assign(receptionistA1, receptionRole, tenantA, hospitalA1, null, null);
        assertThat(raw("GET", "/api/v1/rbac/roles", null, token, null).statusCode()).isEqualTo(200);
        jdbc.update("UPDATE auth_user_accounts SET account_status = 'SUSPENDED' WHERE id = ?", receptionistA1);
        assertThat(resolver.load(receptionistA1, null).active()).isFalse();
        assertThat(resolver.load(receptionistA1, null).permissions()).isEmpty();
    }

    @Test
    void multiHospitalStaffGetThePermissionsOfTheSelectedHospitalOnly() throws Exception {
        UUID doctor = user(tenantA, hospitalA1);
        assign(doctor, receptionRole, tenantA, hospitalA1, null, null);
        assign(doctor, receptionRole, tenantA, hospitalA2, null, null);
        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA2, "changes", List.of(change("appointment.book", "DENY"))), hospitalAdminA2, 200);

        String token = token(doctor, tenantA, hospitalA1, false);
        JsonNode inA1 = send("GET", "/api/v1/access/me?hospitalId=" + hospitalA1, null, token, 200);
        JsonNode inA2 = send("GET", "/api/v1/access/me?hospitalId=" + hospitalA2, null, token, 200);
        JsonNode inB1 = send("GET", "/api/v1/access/me?hospitalId=" + hospitalB1, null, token, 200);
        assertThat(list(inA1.path("permissions"))).contains("appointment.book");
        assertThat(inA2.path("hospitalAuthorized").asBoolean()).isTrue();
        assertThat(inA2.path("hospitalId").asText()).isEqualTo(hospitalA2.toString());
        assertThat(list(inA2.path("permissions"))).doesNotContain("appointment.book").contains("appointment.read");
        assertThat(inB1.path("hospitalAuthorized").asBoolean()).isFalse();   // never another organisation's hospital
        assertThat(list(inA1.path("authorizedHospitals"))).contains(hospitalA1.toString(), hospitalA2.toString());

        // A receptionist of A1 only is not authorised for A2, even with a valid hospital id.
        EffectiveAccess onlyA1 = resolver.load(receptionistA1, hospitalA2);
        assertThat(onlyA1.hospitalAuthorized()).isFalse();
        assertThat(onlyA1.hospitalId()).isEqualTo(hospitalA1);

        JsonNode check = send("POST", "/api/v1/access/me/check", Map.of("permission", "appointment.book",
                "hospitalId", hospitalA2), token, 200);
        assertThat(check.path("allowed").asBoolean()).isFalse();
    }

    @Test
    void escalationSafeguardsResetAndHistory() throws Exception {
        UUID hsa = roleId("HOSPITAL_SUPER_ADMIN");
        JsonNode own = send("PUT", "/api/v1/access/policy", Map.of("roleId", hsa, "scope", "HOSPITAL",
                "hospitalId", hospitalA1, "changes", List.of(change("billing.refund.approve", "ALLOW"))), hospitalAdminA1, 403);
        assertThat(own.path("detail").asText()).contains("role you hold yourself");
        // ... the organisation administrator may decide it for that hospital.
        send("PUT", "/api/v1/access/policy", Map.of("roleId", hsa, "scope", "HOSPITAL", "hospitalId", hospitalA1,
                "changes", List.of(change("billing.refund.approve", "ALLOW"))), tenantAdminA, 200);

        // No self-assignment, and hospital administrators stay inside their hospital.
        send("POST", "/api/v1/rbac/users/" + hospitalAdminA1Id + "/roles", Map.of("roleId", roleId("HOSPITAL_ADMIN"),
                "organizationId", tenantA, "hospitalId", hospitalA1), hospitalAdminA1, 403);
        send("POST", "/api/v1/rbac/users/" + tenantAdminAId + "/roles", Map.of("roleId", roleId("PLATFORM_ADMIN")),
                tenantAdminA, 403);

        send("PUT", "/api/v1/access/policy", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "hospitalId", hospitalA1, "reason", "IT", "changes", List.of(change("appointment.book", "DENY"),
                        change("appointment.read", "DENY"))), hospitalAdminA1, 200);
        assertThat(permissions(receptionistA1, null)).doesNotContain("appointment.book", "appointment.read");
        JsonNode reset = send("POST", "/api/v1/access/policy/reset", Map.of("roleId", receptionRole, "scope", "HOSPITAL",
                "tenantId", tenantA, "hospitalId", hospitalA1, "reason", "Back to defaults"), hospitalAdminA1, 200);
        assertThat(reset.path("message").asText()).isEqualTo("Hospital permissions have been restored to the inherited defaults.");
        assertThat(permissions(receptionistA1, null)).contains("appointment.book", "appointment.read");

        JsonNode history = send("GET", "/api/v1/access/history?hospitalId=" + hospitalA1 + "&size=50", null,
                hospitalAdminA1, 200);
        assertThat(history.path("totalElements").asLong()).isGreaterThanOrEqualTo(5);
        assertThat(history.path("content").get(0).path("action").asText()).isEqualTo("OVERRIDE_RESET");
        assertThat(history.path("content").get(0).path("reason").asText()).isEqualTo("Back to defaults");
        // Another organisation sees none of it.
        JsonNode other = send("GET", "/api/v1/access/history?size=50", null, tenantAdminB, 200);
        for (JsonNode e : other.path("content")) {
            assertThat(e.path("tenantId").asText()).isNotEqualTo(tenantA.toString());
        }
    }

    @Test
    void allRolesRestrictionAndPreviewBeforeSaving() throws Exception {
        JsonNode preview = send("POST", "/api/v1/access/policy/preview", Map.of("roleId", receptionRole,
                "scope", "TENANT", "tenantId", tenantA, "changes", List.of(change("appointment.read", "DENY"))),
                tenantAdminA, 200);
        assertThat(list(preview.path("lost"))).containsExactly("appointment.read");
        assertThat(preview.path("affectedUsers").asLong()).isEqualTo(2);
        assertThat(permissions(receptionistA1, null)).contains("appointment.read");     // nothing saved

        send("PUT", "/api/v1/access/policy", Map.of("scope", "HOSPITAL", "hospitalId", hospitalA1,
                "reason", "Booking paused", "changes", List.of(change("appointment.book", "DENY"))), hospitalAdminA1, 200);
        assertThat(permissions(receptionistA1, null)).doesNotContain("appointment.book");
        assertThat(permissions(receptionistA2, null)).contains("appointment.book");
    }

    @Test
    void expiredFutureAndInactiveGrantsAreIgnored() throws Exception {
        UUID temp = user(tenantA, hospitalA1);
        assign(temp, receptionRole, tenantA, hospitalA1, OffsetDateTime.now().minusDays(2), OffsetDateTime.now().minusMinutes(1));
        assertThat(resolver.load(temp, null).permissions()).isEmpty();
        UUID future = user(tenantA, hospitalA1);
        OffsetDateTime starts = OffsetDateTime.now().plusHours(2);
        assign(future, receptionRole, tenantA, hospitalA1, starts, null);
        EffectiveAccess f = resolver.load(future, null);
        assertThat(f.permissions()).isEmpty();
        assertThat(f.expiresAt()).isCloseTo(starts.toInstant(), org.assertj.core.api.Assertions.within(1, ChronoUnit.MILLIS));
        jdbc.update("UPDATE auth_roles SET status = 'INACTIVE' WHERE id = ?", receptionRole);
        assertThat(resolver.load(receptionistA1, null).permissions()).doesNotContain("appointment.read");
    }

    @Test
    void catalogueShowsFriendlyNamesGroupedByModule() throws Exception {
        JsonNode perms = send("GET", "/api/v1/access/permissions?module=HEALTHCARE", null, tenantAdminA, 200);
        JsonNode merge = null;
        for (JsonNode p : perms) {
            if (p.path("code").asText().equals("healthcare.consumer.merge")) {
                merge = p;
            }
        }
        assertThat(merge).isNotNull();
        assertThat(merge.path("displayName").asText()).isEqualTo("Merge duplicate patients");
        assertThat(merge.path("moduleName").asText()).isEqualTo("Patients & service catalogue");
        assertThat(merge.path("submoduleName").asText()).isEqualTo("Duplicate patients");
        JsonNode roles = send("GET", "/api/v1/access/roles", null, tenantAdminA, 200);
        for (JsonNode r : roles) {
            assertThat(r.path("code").asText()).isNotEqualTo("PLATFORM_ADMIN");
        }
    }

    @Test
    void resolutionCostAtScale() throws Exception {
        // 300 hospitals with overrides, 2,000 assignments and the full catalogue.
        List<UUID> hospitals = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            UUID h = UUID.randomUUID();
            hospitals.add(h);
            HOSPITAL_OWNERS.put(h, tenantA);
        }
        UUID book = jdbc.queryForObject("SELECT id FROM auth_permissions WHERE code = 'appointment.book'", UUID.class);
        List<Object[]> overrides = new ArrayList<>();
        for (UUID h : hospitals) {
            overrides.add(new Object[] {UUID.randomUUID(), tenantA, h, receptionRole, book});
        }
        jdbc.batchUpdate("INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, "
                + "decision, created_at, updated_at, version) VALUES (?, ?, ?, ?, ?, 'DENY', now(), now(), 0)", overrides);
        UUID busy = user(tenantA, hospitals.get(0));
        List<Object[]> assignments = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            assignments.add(new Object[] {UUID.randomUUID(), busy, receptionRole, tenantA, hospitals.get(i % 300)});
        }
        jdbc.batchUpdate("INSERT INTO auth_user_role_assignments (id, user_account_id, role_id, organization_id, hospital_id, "
                + "effective_from, status, created_at, updated_at, version) VALUES (?, ?, ?, ?, ?, now() - interval '1 day', "
                + "'ACTIVE', now(), now(), 0)", assignments);

        long q0 = store.queryCount();
        long t0 = System.nanoTime();
        EffectiveAccess cold = resolver.load(busy, hospitals.get(5));
        long coldMicros = (System.nanoTime() - t0) / 1000;
        long coldQueries = store.queryCount() - q0;
        int n = 2000;
        long q1 = store.queryCount();
        long t1 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            resolver.load(busy, hospitals.get(5));
        }
        double warmMicros = (System.nanoTime() - t1) / 1000.0 / n;
        double warmQueries = (store.queryCount() - q1) / (double) n;
        long t2 = System.nanoTime();
        int checks = 1_000_000;
        int hits = 0;
        for (int i = 0; i < checks; i++) {
            if (cold.has(i % 2 == 0 ? "appointment.read" : "appointment.cancel")) {
                hits++;
            }
        }
        double checkNanos = (System.nanoTime() - t2) / (double) checks;
        System.out.printf("RBAC scale: cold resolve %d us (%d queries), warm resolve %.1f us (%.2f queries), "
                + "membership check %.1f ns (%d hits)%n", coldMicros, coldQueries, warmMicros, warmQueries, checkNanos, hits);
        assertThat(cold.permissions()).contains("appointment.read").doesNotContain("appointment.book");
        assertThat(warmQueries).isLessThanOrEqualTo(1.0);
    }

    // ------------------------------------------------------------------ helpers

    @Test
    void platformAdminListsRolesOfOneOrganisation() throws Exception {
        HttpResponse<String> r = raw("GET", "/api/v1/access/roles?tenantId=" + tenantA, null, prime, null);
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(json.readTree(r.body()).isArray()).isTrue();
    }

    // ------------------------------------------------------------------ Phase 18: administration levels

    @Test
    void hospitalSuperAdminCreatesLowerLevelRolesOfOwnHospitalOnly() throws Exception {
        String code = "ITSR_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        JsonNode role = send("POST", "/api/v1/access/roles", map("code", code, "name", "IT senior receptionist",
                "hospitalId", hospitalA1, "templateRoleId", receptionRole), hospitalAdminA1, 201);
        assertThat(role.path("ownerHospitalId").asText()).isEqualTo(hospitalA1.toString());
        assertThat(role.path("ownerTenantId").asText()).isEqualTo(tenantA.toString());
        assertThat(role.path("adminLevel").asInt()).isEqualTo(10);
        assertThat(role.path("levelName").asText()).isEqualTo("Operational / clinical staff");
        // The template's three allowed permissions are copied where delegable, never silently dropped.
        assertThat(role.path("copiedPermissions").asInt() + role.path("skippedPermissions").asInt()).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM auth_permission_policy_audit WHERE role_id = ? AND action = 'ROLE_CREATED'",
                UUID.fromString(role.path("id").asText()))).isEqualTo(1);

        // Not another hospital, not the hospital super administrator's own level or above.
        HttpResponse<String> other = raw("POST", "/api/v1/access/roles", map("code", code + "X", "name", "x",
                "hospitalId", hospitalA2), hospitalAdminA1, null);
        assertThat(other.statusCode()).isEqualTo(403);
        HttpResponse<String> higher = raw("POST", "/api/v1/access/roles", map("code", code + "Y", "name", "Deputy super admin",
                "hospitalId", hospitalA1, "adminLevel", 70), hospitalAdminA1, null);
        assertThat(higher.statusCode()).isEqualTo(403);
        assertThat(higher.body()).contains("You cannot create a role above your permitted administration level.");
        // A department-head level role is below the hospital super administrator: allowed.
        send("POST", "/api/v1/access/roles", map("code", code + "H", "name", "IT department coordinator",
                "hospitalId", hospitalA1, "adminLevel", 50), hospitalAdminA1, 201);
    }

    @Test
    void rolesAtOrAboveTheAdministratorsLevelAreReadOnlyAndCannotBeAssigned() throws Exception {
        // A colleague-level administrative role of the same organisation (level 70, not held by the actor).
        UUID hsa = UUID.randomUUID();
        jdbc.update("INSERT INTO auth_roles (id, code, name, system_defined, status, owner_tenant_id, admin_level, created_at, updated_at, version) "
                + "VALUES (?, ?, 'IT deputy super admin', false, 'ACTIVE', ?, 70, now(), now(), 0)", hsa,
                "ITDSA_" + hsa.toString().substring(0, 8).toUpperCase(), tenantA);
        JsonNode policy = send("GET", "/api/v1/access/policy?roleId=" + hsa + "&scope=HOSPITAL&tenantId=" + tenantA
                + "&hospitalId=" + hospitalA1, null, hospitalAdminA1, 200);
        assertThat(policy.path("editable").asBoolean()).isFalse();
        assertThat(policy.path("readOnlyReason").asText()).contains("administration level");
        HttpResponse<String> change = raw("PUT", "/api/v1/access/policy", map("roleId", hsa, "scope", "HOSPITAL",
                "tenantId", tenantA, "hospitalId", hospitalA1, "reason", "try",
                "changes", List.of(change("appointment.read", "DENY"))), hospitalAdminA1, null);
        assertThat(change.statusCode()).isEqualTo(403);

        // Assigning the equal-level role to a colleague is refused (the level rule itself is covered in
        // RoleAssignmentPolicyServiceTest; here the request must simply not succeed).
        HttpResponse<String> promote = raw("POST", "/api/v1/rbac/users/" + receptionistA1 + "/roles",
                map("roleId", hsa, "organizationId", tenantA, "hospitalId", hospitalA1), hospitalAdminA1, null);
        assertThat(promote.statusCode()).isEqualTo(403);
        assertThat(count("SELECT count(*) FROM auth_user_role_assignments WHERE user_account_id = ? AND role_id = ?",
                receptionistA1, hsa)).isZero();
    }

    private static Map<String, String> change(String code, String decision) {
        return Map.of("permissionCode", code, "decision", decision);
    }

    private List<String> permissions(UUID user, UUID hospital) {
        return List.copyOf(resolver.load(user, hospital).permissions());
    }

    private static JsonNode entry(JsonNode policy, String code) {
        for (JsonNode e : policy.path("entries")) {
            if (e.path("code").asText().equals(code)) {
                return e;
            }
        }
        throw new AssertionError("No entry " + code);
    }

    private static List<String> list(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private UUID roleId(String code) {
        return jdbc.queryForObject("SELECT id FROM auth_roles WHERE code = ?", UUID.class, code);
    }

    private UUID user(UUID org, UUID primaryHospital) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO auth_user_accounts (id, username, normalized_username, display_name, user_type, account_status,
                    organization_id, primary_hospital_id, mobile_access_enabled, web_access_enabled, created_at, updated_at, version)
                VALUES (?, ?, ?, 'RBAC IT', 'STAFF', 'ACTIVE', ?, ?, true, true, now(), now(), 0)""",
                id, "rbac." + id, "rbac." + id, org, primaryHospital);
        return id;
    }

    private void assign(UUID user, UUID role, UUID org, UUID hospital, OffsetDateTime from, OffsetDateTime until) {
        jdbc.update("""
                INSERT INTO auth_user_role_assignments (id, user_account_id, role_id, organization_id, hospital_id,
                    effective_from, effective_until, status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', now(), now(), 0)""",
                UUID.randomUUID(), user, role, org, hospital, from == null ? OffsetDateTime.now().minusDays(1) : from, until);
    }

    /** A signed access token with a live session and an EMPTY authorities claim. */
    private String token(UUID userId, UUID org, UUID hospital, boolean primeAdmin) {
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO auth_user_sessions (id, user_account_id, login_method, status, authenticated_at, last_activity_at,
                    expires_at, created_at, updated_at, version)
                VALUES (?, ?, 'PASSWORD', 'ACTIVE', now(), now(), now() + interval '1 hour', now(), now(), 0)""",
                session, userId);
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("moms-auth-service").issuedAt(now).expiresAt(now.plusSeconds(900))
                .subject(userId.toString()).audience(List.of("moms-platform")).id(UUID.randomUUID().toString())
                .claim("username", "rbac." + userId).claim("userType", "STAFF").claim("sessionId", session.toString())
                .claim("authTime", now.getEpochSecond()).claim("primeSuperAdmin", primeAdmin)
                .claim("roles", List.of()).claim("authorities", List.of());
        if (org != null) {
            claims.claim("organizationId", org.toString());
        }
        if (hospital != null) {
            claims.claim("hospitalId", hospital.toString());
        }
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build(),
                claims.build())).getTokenValue();
    }

    private HttpResponse<String> raw(String method, String path, Object body, String token, String stamp) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (stamp != null) {
            b.header("X-Authz-Stamp", stamp);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode send(String method, String path, Object body, String token, int expected) throws Exception {
        HttpResponse<String> r = raw(method, path, body, token, null);
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body() == null || r.body().isBlank() ? json.createObjectNode() : json.readTree(r.body());
    }

    @SuppressWarnings("unused")
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}

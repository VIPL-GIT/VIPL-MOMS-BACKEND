package com.tattvamedha.moms.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Staff alert recipients for notification-service: by staff ID and by permission at one hospital. Checks that
 * other hospitals, other organisations, revoked or expired role assignments and disabled accounts are never returned,
 * and that only service tokens may ask.
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StaffRecipientsIT {

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("AUTH_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("moms.services.notification.enabled", () -> "false");
    }

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();

    private UUID user(UUID org, UUID primaryHospital, UUID staffId, String status, boolean mobile) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO auth_user_accounts (id, username, normalized_username, display_name, user_type, account_status,
                    organization_id, primary_hospital_id, staff_id, mobile_access_enabled, web_access_enabled, created_at, updated_at, version)
                VALUES (?, ?, ?, 'Staff IT', 'STAFF', ?, ?, ?, ?, ?, ?, now(), now(), 0)""",
                id, "sr." + id, "sr." + id, status, org, primaryHospital, staffId, mobile, mobile);
        return id;
    }

    private UUID role(String... permissions) {
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO auth_roles (id, code, name, system_defined, status, created_at, updated_at, version) VALUES (?, ?, 'IT role', false, 'ACTIVE', now(), now(), 0)",
                role, "IT_" + role.toString().substring(0, 8).toUpperCase());
        for (String code : permissions) {
            UUID perm = jdbc.queryForList("SELECT id FROM auth_permissions WHERE code = ?", UUID.class, code).stream().findFirst().orElseGet(() -> {
                UUID p = UUID.randomUUID();
                jdbc.update("INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, status, created_at, updated_at, version) VALUES (?, ?, 'IT', 'it', 'do', 'ACTIVE', now(), now(), 0)", p, code);
                return p;
            });
            jdbc.update("INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version) VALUES (?, ?, ?, 'ALLOW', 'ACTIVE', now(), now(), 0)",
                    UUID.randomUUID(), role, perm);
        }
        return role;
    }

    private void assign(UUID user, UUID role, UUID hospitalId, String status, OffsetDateTime until) {
        jdbc.update("""
                INSERT INTO auth_user_role_assignments (id, user_account_id, role_id, organization_id, hospital_id, effective_from, effective_until,
                    status, revoked_at, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), 0)""",
                UUID.randomUUID(), user, role, tenant, hospitalId, OffsetDateTime.now().minusDays(10), until, status,
                "REVOKED".equals(status) ? OffsetDateTime.now().minusDays(1) : null);
    }

    @Test
    void permissionRecipientsStayInsideTheHospitalAndOrganisation() throws Exception {
        UUID collector = role("laboratory.sample.collect");
        UUID other = role("billing.read");
        UUID here = user(tenant, hospital, null, "ACTIVE", true);
        assign(here, collector, hospital, "ACTIVE", null);
        UUID viaPrimary = user(tenant, hospital, null, "ACTIVE", true);
        assign(viaPrimary, collector, null, "ACTIVE", null); // organisation-wide role, primary hospital matches
        UUID otherHospital = user(tenant, UUID.randomUUID(), null, "ACTIVE", true);
        assign(otherHospital, collector, UUID.randomUUID(), "ACTIVE", null);
        UUID revoked = user(tenant, hospital, null, "ACTIVE", true);
        assign(revoked, collector, hospital, "REVOKED", null);
        UUID expired = user(tenant, hospital, null, "ACTIVE", true);
        assign(expired, collector, hospital, "ACTIVE", OffsetDateTime.now().minusHours(1));
        UUID locked = user(tenant, hospital, null, "LOCKED", true);
        assign(locked, collector, hospital, "ACTIVE", null);
        UUID noAccess = user(tenant, hospital, null, "ACTIVE", false);
        assign(noAccess, collector, hospital, "ACTIVE", null);
        UUID wrongPermission = user(tenant, hospital, null, "ACTIVE", true);
        assign(wrongPermission, other, hospital, "ACTIVE", null);

        List<String> ids = ids("authority=laboratory.sample.collect");
        assertThat(ids).containsExactlyInAnyOrder(here.toString(), viaPrimary.toString());
        // A malformed permission name is ignored rather than passed to SQL.
        assertThat(ids("authority=lab%25")).isEmpty();
    }

    @Test
    void namedStaffAreResolvedOnlyWithinTheOrganisation() throws Exception {
        UUID doctorStaff = UUID.randomUUID();
        UUID doctor = user(tenant, hospital, doctorStaff, "ACTIVE", true);
        UUID foreignStaff = UUID.randomUUID();
        user(UUID.randomUUID(), hospital, foreignStaff, "ACTIVE", true); // same staff-id shape, other organisation

        assertThat(ids("staffIds=" + doctorStaff + "&staffIds=" + foreignStaff)).containsExactly(doctor.toString());
        // User tokens cannot ask who works where.
        assertThat(status("/internal/staff-recipients?tenantId=" + tenant + "&hospitalId=" + hospital + "&staffIds=" + doctorStaff,
                token("ACCESS", List.of("users.read")))).isIn(401, 403);
    }

    private List<String> ids(String query) throws Exception {
        String path = "/internal/staff-recipients?tenantId=" + tenant + "&hospitalId=" + hospital + "&" + query;
        HttpResponse<String> r = http.send(request(path, token("SERVICE", List.of("internal.service"))), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        List<String> out = new java.util.ArrayList<>();
        json.readTree(r.body()).path("userIds").forEach(n -> out.add(n.asText()));
        return out;
    }

    private String token(String type, List<String> authorities) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("moms-platform").subject("department-service").issuedAt(now).expiresAt(now.plusSeconds(120))
                .audience(List.of("moms-platform")).claim("tokenType", type).claim("authorities", authorities)
                .claim("sid", UUID.randomUUID().toString()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).getTokenValue();
    }

    private JsonNode get(String path, String bearer) throws Exception {
        HttpResponse<String> response = http.send(request(path, bearer), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private int status(String path, String bearer) throws Exception {
        return http.send(request(path, bearer), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest request(String path, String bearer) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        return builder.build();
    }
}

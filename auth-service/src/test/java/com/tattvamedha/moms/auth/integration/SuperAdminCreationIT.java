package com.tattvamedha.moms.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.security.SecureHashService;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Only the Prime Super Admin can create Tenant / Hospital Super Admins; a Tenant Super Admin then
 * signs in with OTP, sets a password and manages staff across every hospital of the tenant.
 * Runs only when {@code AUTH_IT_DB_URL} is set (same database setup as {@link LoginFlowIT}).
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SuperAdminCreationIT {
    private static final String ADMIN = "it.prime.admin";
    private static final String ADMIN_EMAIL = "it.prime.admin@example.org";
    private static final String ADMIN_PASSWORD = "Swastya#Login2026";
    private static final String OTP = "246810";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired SecureHashService hashes;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("AUTH_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> env("AUTH_IT_DB_USERNAME", "postgres"));
        registry.add("spring.datasource.password", () -> env("AUTH_IT_DB_PASSWORD", "postgres"));
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("moms.services.notification.enabled", () -> "false");
        registry.add("moms.security.otp-dev-log-code", () -> "true");
        registry.add("moms.bootstrap.prime-super-admin.enabled", () -> "true");
        registry.add("moms.bootstrap.prime-super-admin.username", () -> ADMIN);
        registry.add("moms.bootstrap.prime-super-admin.display-name", () -> "IT Prime Admin");
        registry.add("moms.bootstrap.prime-super-admin.email", () -> ADMIN_EMAIL);
        registry.add("moms.bootstrap.prime-super-admin.mobile", () -> "+919812345670");
    }

    @Test
    void primeCreatesSuperAdminsAndTenantSuperAdminManagesTheTenant() throws Exception {
        String prime = adminToken();
        String suffix = Long.toString(System.nanoTime() % 1_000_000);
        UUID org = UUID.randomUUID();
        UUID hospitalA = UUID.randomUUID();
        UUID hospitalB = UUID.randomUUID();
        UUID staffRole = jdbc.queryForObject("SELECT id FROM auth_roles WHERE code = 'STAFF'", UUID.class);

        // Validation: a tenant super admin has no hospital, a hospital super admin needs one.
        send("POST", "/api/v1/admin/super-admins", Map.of("level", "TENANT_SUPER_ADMIN", "username", "x" + suffix,
                "displayName", "X", "email", "x" + suffix + "@example.org", "organizationId", org,
                "primaryHospitalId", hospitalA), prime, 400);
        send("POST", "/api/v1/admin/super-admins", Map.of("level", "HOSPITAL_SUPER_ADMIN", "username", "y" + suffix,
                "displayName", "Y", "email", "y" + suffix + "@example.org", "organizationId", org), prime, 400);

        // Prime creates a Tenant Super Admin.
        String tsaName = "tsa." + suffix;
        JsonNode tsa = send("POST", "/api/v1/admin/super-admins", Map.of("level", "TENANT_SUPER_ADMIN",
                "username", tsaName, "displayName", "Tenant Owner", "email", tsaName + "@example.org",
                "mobileNumber", "+9197" + pad(suffix), "organizationId", org, "reason", "new customer"), prime, 201);
        assertThat(tsa.path("accountStatus").asText()).isEqualTo("FIRST_LOGIN_SETUP_REQUIRED");
        assertThat(tsa.path("primaryHospitalId").isNull() || tsa.path("primaryHospitalId").isMissingNode()).isTrue();
        assertThat(send("GET", "/api/v1/rbac/users/" + tsa.path("id").asText() + "/roles", null, prime, 200).toString())
                .contains("TENANT_SUPER_ADMIN");

        // Prime creates a Hospital Super Admin.
        String hsaName = "hsa." + suffix;
        JsonNode hsa = send("POST", "/api/v1/admin/super-admins", Map.of("level", "HOSPITAL_SUPER_ADMIN",
                "username", hsaName, "displayName", "Hospital Head", "email", hsaName + "@example.org",
                "organizationId", org, "primaryHospitalId", hospitalA), prime, 201);
        assertThat(hsa.path("primaryHospitalId").asText()).isEqualTo(hospitalA.toString());

        // Tenant Super Admin: first sign-in with OTP, set password.
        String tsaToken = firstLogin(tsaName, "Tenant#Owner2026");

        // Only the Prime Super Admin can create super admins.
        send("POST", "/api/v1/admin/super-admins", Map.of("level", "HOSPITAL_SUPER_ADMIN", "username", "z" + suffix,
                "displayName", "Z", "email", "z" + suffix + "@example.org", "organizationId", org,
                "primaryHospitalId", hospitalB), tsaToken, 403);

        // The Tenant Super Admin creates staff in two different hospitals of the tenant ...
        for (UUID hospital : List.of(hospitalA, hospitalB)) {
            String name = "staff." + hospital.toString().substring(0, 6) + suffix;
            send("POST", "/api/v1/admin/staff-users", Map.of("username", name, "displayName", "Staff",
                    "email", name + "@example.org", "organizationId", org, "primaryHospitalId", hospital,
                    "roleIds", List.of(staffRole)), tsaToken, 201);
        }
        // ... but not in another tenant.
        send("POST", "/api/v1/admin/staff-users", Map.of("username", "other." + suffix, "displayName", "Other",
                "email", "other." + suffix + "@example.org", "organizationId", UUID.randomUUID(),
                "primaryHospitalId", hospitalA, "roleIds", List.of(staffRole)), tsaToken, 400);

        // Sees every user of the tenant (itself, the hospital super admin and both staff), and can edit them.
        JsonNode visible = send("GET", "/api/v1/admin/users", null, tsaToken, 200);
        assertThat(visible.path("totalElements").asLong()).isEqualTo(4);
        assertThat(visible.path("content").size()).isEqualTo(4);
        // Paged in the database: 2 per page, stable order, filtered counts.
        JsonNode firstPage = send("GET", "/api/v1/admin/users?size=2&sort=username,asc", null, tsaToken, 200);
        assertThat(firstPage.path("content").size()).isEqualTo(2);
        assertThat(firstPage.path("totalPages").asInt()).isEqualTo(2);
        assertThat(firstPage.path("hasNext").asBoolean()).isTrue();
        JsonNode secondPage = send("GET", "/api/v1/admin/users?size=2&page=1&sort=username,asc", null, tsaToken, 200);
        assertThat(secondPage.path("last").asBoolean()).isTrue();
        assertThat(secondPage.path("content").get(0).path("username").asText())
                .isGreaterThan(firstPage.path("content").get(1).path("username").asText());
        JsonNode searched = send("GET", "/api/v1/admin/users?search=" + hsa.path("username").asText(), null, tsaToken, 200);
        assertThat(searched.path("totalElements").asLong()).isEqualTo(1);
        JsonNode archivedOnly = send("GET", "/api/v1/admin/users?status=ARCHIVED", null, tsaToken, 200);
        assertThat(archivedOnly.path("totalElements").asLong()).isZero();
        send("GET", "/api/v1/admin/users?size=500", null, tsaToken, 400);
        send("GET", "/api/v1/admin/users?sort=passwordHash,asc", null, tsaToken, 400);
        send("GET", "/api/v1/admin/users?status=NOPE", null, tsaToken, 400);
        send("PUT", "/api/v1/admin/users/" + hsa.path("id").asText(),
                Map.of("displayName", "Hospital Head (A)", "reason", "rename"), tsaToken, 200);

        // ---- Phase 20: user directory search and filters (server-side, inside the administrator's scope)
        String nurseName = "nurse.dir." + suffix;
        send("POST", "/api/v1/admin/staff-users", Map.of("username", nurseName, "displayName", "Kavya Directory Nurse",
                "email", nurseName + "@Example.org", "mobileNumber", "+9196" + pad(suffix), "organizationId", org,
                "primaryHospitalId", hospitalB, "roleIds", List.of(staffRole)), tsaToken, 201);
        String digits = "96" + pad(suffix);
        // Name (partial, any case), email, username and phone in different spellings find the same person.
        for (String q : List.of("kavya", "DIRECTORY nur", nurseName + "@example.org", nurseName, digits.substring(0, 5) + " " + digits.substring(5),
                "+91" + digits.substring(0, 5) + "-" + digits.substring(5), "0091 " + digits)) {
            JsonNode found = send("GET", "/api/v1/admin/users?search=" + enc(q), null, tsaToken, 200);
            assertThat(found.path("totalElements").asLong()).as("search '%s'", q).isEqualTo(1);
            assertThat(found.path("content").get(0).path("displayName").asText()).isEqualTo("Kavya Directory Nurse");
            // The list row carries roles and hospitals, never secrets.
            assertThat(found.path("content").get(0).path("roles").get(0).path("code").asText()).isEqualTo("STAFF");
            assertThat(found.path("content").get(0).toString()).doesNotContainIgnoringCase("hash").doesNotContain("\"password\"").doesNotContain("token");
        }
        // Role filter, hospital filter and combinations; counts are server-side.
        assertThat(send("GET", "/api/v1/admin/users?roles=HOSPITAL_SUPER_ADMIN", null, tsaToken, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(send("GET", "/api/v1/admin/users?roles=STAFF,HOSPITAL_SUPER_ADMIN", null, tsaToken, 200)
                .path("totalElements").asLong()).isEqualTo(4);
        assertThat(send("GET", "/api/v1/admin/users?hospitalId=" + hospitalB, null, tsaToken, 200)
                .path("totalElements").asLong()).isEqualTo(2);
        assertThat(send("GET", "/api/v1/admin/users?hospitalId=" + hospitalB + "&roles=STAFF&search=kavya", null, tsaToken, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(send("GET", "/api/v1/admin/users?hospitalId=" + hospitalA + "&search=kavya", null, tsaToken, 200)
                .path("totalElements").asLong()).isZero();
        assertThat(send("GET", "/api/v1/admin/users?activation=PENDING&locked=false&webAccess=true", null, tsaToken, 200)
                .path("totalElements").asLong()).isEqualTo(4);
        JsonNode pageTwo = send("GET", "/api/v1/admin/users?size=2&page=2&sort=displayName,asc", null, tsaToken, 200);
        assertThat(pageTwo.path("totalElements").asLong()).isEqualTo(5);
        assertThat(pageTwo.path("content").size()).isEqualTo(1);
        // Never another organisation; unknown filters are refused cleanly.
        send("GET", "/api/v1/admin/users?tenantId=" + UUID.randomUUID(), null, tsaToken, 403);
        send("GET", "/api/v1/admin/users?activation=SOON", null, tsaToken, 400);
        // The platform administrator can filter by organisation.
        assertThat(send("GET", "/api/v1/admin/users?tenantId=" + org + "&search=kavya", null, prime, 200)
                .path("totalElements").asLong()).isEqualTo(1);
    }

    private String firstLogin(String username, String password) throws Exception {
        JsonNode start = send("POST", "/api/v1/auth/otp/request", Map.of("identifier", username), null, 202);
        JsonNode verified = verifyOtp(start.path("challengeId").asText(), "/api/v1/auth/otp/verify");
        return send("POST", "/api/v1/auth/first-login/setup", Map.of("setupToken", verified.path("setupToken").asText(),
                "password", password, "confirmPassword", password), null, 200).path("accessToken").asText();
    }

    private String adminToken() throws Exception {
        // The prime administrator keeps at most two sessions: start clean.
        jdbc.update("UPDATE auth_user_sessions SET status = 'REVOKED' WHERE user_account_id = "
                + "(SELECT id FROM auth_user_accounts WHERE normalized_username = ?)", ADMIN);
        int login = status("POST", "/api/v1/auth/password/login", Map.of("identifier", ADMIN, "password", ADMIN_PASSWORD));
        if (login != 200) {
            JsonNode start = send("POST", "/api/v1/auth/otp/request", Map.of("identifier", ADMIN), null, 202);
            JsonNode verified = verifyOtp(start.path("challengeId").asText(), "/api/v1/auth/otp/verify");
            send("POST", "/api/v1/auth/first-login/setup", Map.of("setupToken", verified.path("setupToken").asText(),
                    "password", ADMIN_PASSWORD, "confirmPassword", ADMIN_PASSWORD), null, 200);
            // The prime administrator keeps at most two sessions: start clean.
            jdbc.update("UPDATE auth_user_sessions SET status = 'REVOKED' WHERE user_account_id = "
                    + "(SELECT id FROM auth_user_accounts WHERE normalized_username = ?)", ADMIN);
        }
        return send("POST", "/api/v1/auth/password/login", Map.of("identifier", ADMIN, "password", ADMIN_PASSWORD),
                null, 200).path("accessToken").asText();
    }

    private JsonNode verifyOtp(String challengeId, String path) throws Exception {
        jdbc.update("UPDATE auth_otp_challenges SET code_hash = ? WHERE id = ?", hashes.hash(OTP), UUID.fromString(challengeId));
        return send("POST", path, Map.of("challengeId", challengeId, "otp", OTP), null, 200);
    }

    private JsonNode send(String method, String path, Object body, String bearer, int expected) throws Exception {
        HttpResponse<String> response = http.send(request(method, path, body, bearer), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(method + " " + path + " -> " + response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }

    private int status(String method, String path, Object body) throws Exception {
        return http.send(request(method, path, body, null), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest request(String method, String path, Object body, String bearer) throws Exception {
        Map<String, Object> payload = body == null ? null : new LinkedHashMap<>((Map<String, Object>) body);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Device-Installation-ID", "it-admin-device")
                .method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        return request.build();
    }

    private static String pad(String suffix) {
        return String.format("%08d", Long.parseLong(suffix));
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}

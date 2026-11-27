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
 * Administrator user management end to end: edit, set / reset password, forgot password,
 * delete (archive) and restore users, and role edit / delete / revoke.
 * Runs only when {@code AUTH_IT_DB_URL} is set (same database setup as {@link LoginFlowIT}).
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminUserManagementIT {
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
    void administratorManagesUsersPasswordsAndRoles() throws Exception {
        String admin = adminToken();
        String suffix = Long.toString(System.nanoTime() % 1_000_000);
        UUID org = UUID.randomUUID();
        UUID hospital = UUID.randomUUID();
        UUID staffRole = jdbc.queryForObject("SELECT id FROM auth_roles WHERE code = 'STAFF'", UUID.class);

        // Create a staff user (first-login pending).
        JsonNode created = send("POST", "/api/v1/admin/staff-users", Map.of(
                "username", "it.staff." + suffix, "displayName", "IT Staff",
                "email", "it.staff." + suffix + "@example.org", "mobileNumber", "+9198" + pad(suffix),
                "organizationId", org, "primaryHospitalId", hospital, "roleIds", List.of(staffRole)),
                admin, 201);
        String userId = created.path("id").asText();
        assertThat(created.path("accountStatus").asText()).isEqualTo("FIRST_LOGIN_SETUP_REQUIRED");

        // Edit.
        String username = "it.staff.one." + suffix;
        JsonNode edited = send("PUT", "/api/v1/admin/users/" + userId,
                Map.of("username", username, "displayName", "IT Staff One", "reason", "typo"), admin, 200);
        assertThat(edited.path("username").asText()).isEqualTo(username);
        assertThat(edited.path("displayName").asText()).isEqualTo("IT Staff One");
        send("PUT", "/api/v1/admin/users/" + userId, Map.of("username", ADMIN, "reason", "dup"), admin, 409);

        // Admin sets a temporary password: the user can sign in but must change it first.
        String temporary = "Temp#Pass2026xy";
        send("POST", "/api/v1/admin/users/" + userId + "/password/set",
                Map.of("newPassword", temporary, "confirmPassword", "Mismatch#2026xy", "reason", "helpdesk"), admin, 400);
        JsonNode afterSet = send("POST", "/api/v1/admin/users/" + userId + "/password/set",
                Map.of("newPassword", temporary, "confirmPassword", temporary, "reason", "helpdesk"), admin, 200);
        assertThat(afterSet.path("accountStatus").asText()).isEqualTo("ACTIVE");
        String staff = send("POST", "/api/v1/auth/password/login",
                Map.of("identifier", username, "password", temporary), null, 200).path("accessToken").asText();
        assertThat(send("GET", "/api/v1/profile/security/maintenance", null, staff, 200)
                .path("passwordChangeRequired").asBoolean()).isTrue();
        send("GET", "/api/v1/auth/sessions/count", null, staff, 200);
        send("PUT", "/api/v1/profile/me", Map.of("displayName", "Blocked until changed"), staff, 428);
        String own = "Own#Password2026";
        send("POST", "/api/v1/profile/password/change", Map.of("currentPassword", temporary,
                "newPassword", own, "confirmPassword", own, "logoutOtherDevices", true), staff, 200);
        assertThat(send("GET", "/api/v1/profile/security/maintenance", null, staff, 200)
                .path("passwordChangeRequired").asBoolean()).isFalse();
        assertThat(send("PUT", "/api/v1/profile/me", Map.of("displayName", "IT Staff Self"), staff, 200)
                .path("displayName").asText()).isEqualTo("IT Staff Self");

        // Own security history is visible to the user.
        assertThat(send("GET", "/api/v1/profile/security-events", null, staff, 200).toString())
                .contains("PASSWORD_ADMIN_SET");
        // The gateway's session check: active session -> 204.
        assertThat(status("GET", "/api/v1/auth/sessions/current/validate", null, staff)).isEqualTo(204);

        // Admin reset: password stops working; next sign-in is OTP + choose a new password.
        send("POST", "/api/v1/admin/users/" + userId + "/password/reset", Map.of("reason", "lost phone"), admin, 200);
        // ... and every session of the user is revoked, so the gateway rejects its access tokens.
        assertThat(status("GET", "/api/v1/auth/sessions/current/validate", null, staff)).isEqualTo(401);
        send("POST", "/api/v1/auth/password/login", Map.of("identifier", username, "password", own), null, 409);
        JsonNode otp = send("POST", "/api/v1/auth/otp/request", Map.of("identifier", username), null, 202);
        assertThat(otp.path("firstLoginSetupRequired").asBoolean()).isTrue();
        JsonNode verified = verifyOtp(otp.path("challengeId").asText(), "/api/v1/auth/otp/verify");
        assertThat(verified.path("nextStep").asText()).isEqualTo("SET_PASSWORD");
        String second = "Second#Pass2026";
        send("POST", "/api/v1/auth/first-login/setup", Map.of("setupToken", verified.path("setupToken").asText(),
                "password", second, "confirmPassword", second), null, 200);
        send("POST", "/api/v1/auth/password/login", Map.of("identifier", username, "password", second), null, 200);

        // Forgot password works for a locked account; a weak password keeps the token usable.
        jdbc.update("UPDATE auth_user_accounts SET account_status = 'LOCKED', locked_until = now() + interval '1 hour', "
                + "failed_login_count = 5 WHERE id = ?", UUID.fromString(userId));
        JsonNode resetOtp = send("POST", "/api/v1/auth/password-reset/otp/request",
                Map.of("identifier", username), null, 202);
        JsonNode resetToken = verifyOtp(resetOtp.path("challengeId").asText(), "/api/v1/auth/password-reset/otp/verify");
        String token = resetToken.path("token").asText();
        send("POST", "/api/v1/auth/password-reset/complete",
                Map.of("resetToken", token, "newPassword", "weakpassword12", "confirmPassword", "weakpassword12"), null, 400);
        String third = "Third#Pass2026z";
        send("POST", "/api/v1/auth/password-reset/complete",
                Map.of("resetToken", token, "newPassword", third, "confirmPassword", third), null, 200);
        send("POST", "/api/v1/auth/password/login", Map.of("identifier", username, "password", third), null, 200);

        // Roles: edit, refuse delete while assigned, revoke from user, then delete.
        JsonNode role = send("POST", "/api/v1/rbac/roles",
                Map.of("code", "IT_TEMP_" + suffix, "name", "IT temp"), admin, 201);
        String roleId = role.path("id").asText();
        assertThat(send("PUT", "/api/v1/rbac/roles/" + roleId, Map.of("name", "IT temporary"), admin, 200)
                .path("name").asText()).isEqualTo("IT temporary");
        send("POST", "/api/v1/rbac/users/" + userId + "/roles", Map.of("roleId", roleId,
                "organizationId", org, "hospitalId", hospital), admin, 200);
        assertThat(send("GET", "/api/v1/rbac/users/" + userId + "/roles", null, admin, 200).toString()).contains(roleId);

        // The user sees every role in force on their own profile, highest first.
        jdbc.update("UPDATE auth_user_sessions SET status = 'REVOKED' WHERE user_account_id = ?", UUID.fromString(userId));
        String self = send("POST", "/api/v1/auth/password/login", Map.of("identifier", username, "password", third),
                null, 200).path("accessToken").asText();
        JsonNode mine = send("GET", "/api/v1/profile/me/roles", null, self, 200);
        List<String> codes = new java.util.ArrayList<>();
        mine.path("roles").forEach(r -> codes.add(r.path("code").asText()));
        assertThat(codes).containsExactlyInAnyOrder("STAFF", "IT_TEMP_" + suffix);
        assertThat(mine.path("highest").path("code").asText()).isEqualTo(codes.get(0));
        assertThat(mine.path("roles").get(1).path("name").asText()).isNotBlank();
        // The platform owner's highest role is Prime super admin.
        assertThat(send("GET", "/api/v1/profile/me/roles", null, admin, 200).path("highest").path("code").asText())
                .isEqualTo("PRIME_SUPER_ADMIN");
        send("DELETE", "/api/v1/rbac/roles/" + roleId, null, admin, 409);
        send("DELETE", "/api/v1/rbac/users/" + userId + "/roles/" + roleId + "?reason=" + enc("no longer needed"), null, admin, 200);
        // A revoked role disappears from the user's own list straight away.
        assertThat(send("GET", "/api/v1/profile/me/roles", null, self, 200).toString()).doesNotContain("IT_TEMP_" + suffix);

        // Sign-in channel: each application only lets in the accounts it is for.
        Map<String, Object> login = Map.of("identifier", username, "password", third);
        send("PUT", "/api/v1/admin/users/" + userId, Map.of("webAccessEnabled", false, "reason", "channel test"), admin, 200);
        jdbc.update("UPDATE auth_user_sessions SET status = 'REVOKED' WHERE user_account_id = ?", UUID.fromString(userId));
        assertThat(sendAs("MOMS Web Portal", "POST", "/api/v1/auth/password/login", login, 403).toString())
                .contains("SIGN_IN_CHANNEL_NOT_ALLOWED").contains("not enabled for the web portal");
        assertThat(sendAs("Swastya", "POST", "/api/v1/auth/password/login", login, 403).toString())
                .contains("SIGN_IN_CHANNEL_NOT_ALLOWED");
        String staffApp = sendAs("MOMS Staff", "POST", "/api/v1/auth/password/login", login, 200).path("refreshToken").asText();
        // Turning mobile access off too stops that app from refreshing its session.
        send("PUT", "/api/v1/admin/users/" + userId, Map.of("webAccessEnabled", true, "reason", "channel test"), admin, 200);
        jdbc.update("UPDATE auth_user_accounts SET mobile_access_enabled = FALSE WHERE id = ?", UUID.fromString(userId));
        assertThat(sendAs("MOMS Staff", "POST", "/api/v1/auth/token/refresh", Map.of("refreshToken", staffApp), 403).toString())
                .contains("not enabled for the MOMS Staff app");
        jdbc.update("UPDATE auth_user_sessions SET status = 'REVOKED' WHERE user_account_id = ?", UUID.fromString(userId));
        sendAs("MOMS Web Portal", "POST", "/api/v1/auth/password/login", login, 200);
        jdbc.update("UPDATE auth_user_accounts SET mobile_access_enabled = TRUE WHERE id = ?", UUID.fromString(userId));
        // The platform administrator uses the portal, not the staff app.
        assertThat(sendAs("MOMS Staff", "POST", "/api/v1/auth/password/login", Map.of("identifier", ADMIN, "password", ADMIN_PASSWORD), 403)
                .toString()).contains("SIGN_IN_CHANNEL_NOT_ALLOWED");
        assertThat(send("DELETE", "/api/v1/rbac/roles/" + roleId, null, admin, 200).path("status").asText()).isEqualTo("ARCHIVED");
        UUID systemRole = jdbc.queryForObject("SELECT id FROM auth_roles WHERE code = 'STAFF'", UUID.class);
        send("DELETE", "/api/v1/rbac/roles/" + systemRole, null, admin, 400);

        // Delete (archive) and restore.
        String adminId = send("GET", "/api/v1/profile/me", null, admin, 200).path("id").asText();
        send("DELETE", "/api/v1/admin/users/" + adminId + "?reason=" + enc("oops"), null, admin, 403);
        JsonNode archived = send("DELETE", "/api/v1/admin/users/" + userId + "?reason=" + enc("left hospital"), null, admin, 200);
        assertThat(archived.path("accountStatus").asText()).isEqualTo("ARCHIVED");
        assertThat(status("POST", "/api/v1/auth/password/login", Map.of("identifier", username, "password", third)))
                .isIn(401, 403, 409);
        send("PUT", "/api/v1/admin/users/" + userId, Map.of("displayName", "x", "reason", "x"), admin, 400);
        JsonNode restored = send("POST", "/api/v1/admin/users/" + userId + "/reactivate",
                Map.of("reason", "rehired", "revokeAllSessions", false), admin, 200);
        assertThat(restored.path("accountStatus").asText()).isEqualTo("FIRST_LOGIN_SETUP_REQUIRED");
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
        return status(method, path, body, null);
    }

    private int status(String method, String path, Object body, String bearer) throws Exception {
        return http.send(request(method, path, body, bearer), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private JsonNode sendAs(String application, String method, String path, Object body, int expected) throws Exception {
        HttpRequest base = request(method, path, body, null);
        HttpRequest withApp = HttpRequest.newBuilder(base, (name, value) -> true).header("X-Client-Application", application).build();
        HttpResponse<String> response = http.send(withApp, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(application + " " + method + " " + path + " -> " + response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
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

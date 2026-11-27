package com.tattvamedha.moms.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.security.SecureHashService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
 * End-to-end check of the only two login methods (OTP, identifier + password) and of the
 * staff first-login password setup, against a real PostgreSQL database migrated by Flyway.
 *
 * <p>Runs only when {@code AUTH_IT_DB_URL} points at an empty PostgreSQL database, e.g.
 * {@code AUTH_IT_DB_URL=jdbc:postgresql://localhost:5432/auth_it mvn -pl services/auth-service -am test}.</p>
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LoginFlowIT {
    private static final String ADMIN = "it.prime.admin";
    private static final String ADMIN_EMAIL = "it.prime.admin@example.org";
    private static final String PASSWORD = "Swastya#Login2026";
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
    void firstLoginThenPasswordAndOtpLogin() throws Exception {
        // 1. First login: OTP request tells the client a password must be set.
        JsonNode otpStart = post("/api/v1/auth/otp/request", Map.of("identifier", ADMIN), null, "browser-1", 202);
        assertThat(otpStart.path("firstLoginSetupRequired").asBoolean()).isTrue();
        assertThat(otpStart.path("nextStep").asText()).isEqualTo("VERIFY_OTP_THEN_SET_PASSWORD");
        assertThat(otpStart.path("setupEndpoint").asText()).isEqualTo("/api/v1/auth/first-login/setup");

        // 2. Verify the OTP: no session yet, only a one-time setup token.
        JsonNode verified = verifyOtp(otpStart.path("challengeId").asText(), "browser-1");
        assertThat(verified.path("nextStep").asText()).isEqualTo("SET_PASSWORD");
        assertThat(verified.path("tokens").isNull() || verified.path("tokens").isMissingNode()).isTrue();
        assertThat(verified.has("setupUrl")).isFalse();
        String setupToken = verified.path("setupToken").asText();
        assertThat(setupToken).isNotBlank();

        // 3. Password login is refused until the password has been set.
        post("/api/v1/auth/password/login", Map.of("identifier", ADMIN, "password", PASSWORD), null, "browser-1", 409);

        // 4. A weak password is rejected without consuming the token; a strong one completes setup.
        post("/api/v1/auth/first-login/setup",
                Map.of("setupToken", setupToken, "password", "weakpassword1!", "confirmPassword", "weakpassword1!"),
                null, "browser-1", 400);
        JsonNode setupTokens = post("/api/v1/auth/first-login/setup",
                Map.of("setupToken", setupToken, "password", PASSWORD, "confirmPassword", PASSWORD),
                null, "browser-1", 200);
        assertThat(setupTokens.path("accessToken").asText()).isNotBlank();
        // The token is single use.
        post("/api/v1/auth/first-login/setup",
                Map.of("setupToken", setupToken, "password", PASSWORD, "confirmPassword", PASSWORD),
                null, "browser-1", 401);

        // 5. Identifier + password login with username and with email.
        JsonNode byUsername = post("/api/v1/auth/password/login",
                Map.of("identifier", ADMIN, "password", PASSWORD), null, "browser-1", 200);
        JsonNode byEmail = post("/api/v1/auth/password/login",
                Map.of("identifier", ADMIN_EMAIL, "password", PASSWORD), null, "browser-2", 200);
        assertThat(byEmail.path("accessToken").asText()).isNotBlank();

        JsonNode me = get("/api/v1/profile/me", byUsername.path("accessToken").asText(), 200);
        assertThat(me.path("accountStatus").asText()).isEqualTo("ACTIVE");
        assertThat(me.has("faceLoginEnabled")).isFalse();

        // The Prime Super Administrator may hold at most two sessions: sign the e-mail session out.
        post("/api/v1/auth/logout", Map.of("refreshToken", byEmail.path("refreshToken").asText()),
                byEmail.path("accessToken").asText(), "browser-2", 200);

        // 6. OTP login for an active account signs in directly, from any device.
        JsonNode otpLogin = post("/api/v1/auth/otp/request", Map.of("identifier", ADMIN), null, "phone-1", 202);
        assertThat(otpLogin.path("firstLoginSetupRequired").asBoolean()).isFalse();
        JsonNode otpSession = verifyOtp(otpLogin.path("challengeId").asText(), "laptop-9");
        assertThat(otpSession.path("nextStep").asText()).isEqualTo("AUTHENTICATED");
        assertThat(otpSession.path("tokens").path("accessToken").asText()).isNotBlank();

        // 7. Refresh works without device binding.
        JsonNode refreshed = post("/api/v1/auth/token/refresh",
                Map.of("refreshToken", otpSession.path("tokens").path("refreshToken").asText()),
                null, "another-device", 200);
        assertThat(refreshed.path("accessToken").asText()).isNotBlank();

        // 8. Removed endpoints are gone (not public, and not routed even with a valid token).
        String bearer = refreshed.path("accessToken").asText();
        for (String removed : List.of("/api/v1/auth/face/verify", "/api/v1/auth/passkey/login/options",
                "/api/v1/auth/first-login/passkey/setup", "/api/v1/auth/first-login/status")) {
            assertThat(status("POST", removed, null)).as(removed).isEqualTo(401);
            assertThat(status("POST", removed, bearer)).as(removed).isIn(404, 405);
        }
        assertThat(status("GET", "/api/v1/access-security/allowed-networks", bearer)).isIn(404, 405);

        // 9. Removed storage is gone after V20.
        Integer leftover = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name IN (
                  'auth_biometric_enrollments','auth_face_challenges','auth_face_attempts','auth_face_liveness_challenges',
                  'auth_passkey_credentials','auth_passkey_challenges','auth_allowed_networks',
                  'auth_registered_devices','auth_user_access_policies')""", Integer.class);
        assertThat(leftover).isZero();
        Integer faceColumns = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_name = 'auth_user_accounts' AND column_name LIKE 'face%'""", Integer.class);
        assertThat(faceColumns).isZero();

        // 10. An email entered by an administrator but never verified (e.g. the password was set by an admin).
        // The prime administrator may hold two sessions: close the earlier ones first.
        post("/api/v1/auth/logout", Map.of("refreshToken", byUsername.path("refreshToken").asText()),
                byUsername.path("accessToken").asText(), "browser-1", 200);
        post("/api/v1/auth/logout", Map.of("refreshToken", refreshed.path("refreshToken").asText()),
                refreshed.path("accessToken").asText(), "another-device", 200);
        jdbc.update("UPDATE auth_user_accounts SET email_verified = false, email_verified_at = NULL WHERE lower(email) = ?",
                ADMIN_EMAIL);
        // A wrong password gets the plain sign-in failure: a stranger cannot learn whether the email exists.
        JsonNode wrong = post("/api/v1/auth/password/login",
                Map.of("identifier", ADMIN_EMAIL, "password", "Not-The-Password#1"), null, "browser-3", 401);
        assertThat(wrong.toString()).doesNotContain("verified");
        // The right password explains how to verify the email.
        JsonNode unverified = post("/api/v1/auth/password/login",
                Map.of("identifier", ADMIN_EMAIL, "password", PASSWORD), null, "browser-3", 409);
        assertThat(unverified.toString()).contains("OTP");
        // Signing in once with an OTP sent to that email verifies it ...
        JsonNode emailOtp = post("/api/v1/auth/otp/request", Map.of("identifier", ADMIN_EMAIL), null, "browser-3", 202);
        assertThat(verifyOtp(emailOtp.path("challengeId").asText(), "browser-3").path("nextStep").asText())
                .isEqualTo("AUTHENTICATED");
        assertThat(jdbc.queryForObject("SELECT email_verified FROM auth_user_accounts WHERE lower(email) = ?",
                Boolean.class, ADMIN_EMAIL)).isTrue();
        // ... and from then on email + password works.
        JsonNode emailSession = post("/api/v1/auth/password/login",
                Map.of("identifier", ADMIN_EMAIL, "password", PASSWORD), null, "browser-3", 200);

        // 11. "Confirm your password" for a sensitive action: a wrong password is a 400 (not a lost session),
        // the right one returns a fresh access token for the same session.
        String bearer3 = emailSession.path("accessToken").asText();
        JsonNode wrongConfirm = post("/api/v1/auth/reauthenticate", Map.of("password", "Not-The-Password#1"), bearer3, "browser-3", 400);
        assertThat(wrongConfirm.toString()).contains("not correct");
        JsonNode confirmed = post("/api/v1/auth/reauthenticate", Map.of("password", PASSWORD), bearer3, "browser-3", 200);
        assertThat(confirmed.path("accessToken").asText()).isNotBlank().isNotEqualTo(bearer3);
        assertThat(confirmed.path("sessionId").asText()).isEqualTo(emailSession.path("sessionId").asText());
    }

    private JsonNode verifyOtp(String challengeId, String device) throws Exception {
        // OTP delivery is a log-only gateway in this test: set a known code for the challenge.
        jdbc.update("UPDATE auth_otp_challenges SET code_hash = ? WHERE id = ?", hashes.hash(OTP), UUID.fromString(challengeId));
        return post("/api/v1/auth/otp/verify", Map.of("challengeId", challengeId, "otp", OTP), null, device, 200);
    }

    private JsonNode post(String path, Object body, String bearer, String device, int expected) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Device-Installation-ID", device)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }

    private JsonNode get(String path, String bearer, int expected) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(expected);
        return json.readTree(response.body());
    }

    private int status(String method, String path, String bearer) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString("{}"));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}

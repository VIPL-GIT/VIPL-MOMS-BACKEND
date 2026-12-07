package com.tattvamedha.moms.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.SecureHashService;
import com.tattvamedha.moms.auth.service.PasswordService;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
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
 * A doctor who is also a patient: one staff account and one Swastya patient account may use the
 * same mobile number and email (V48). Each application signs in to its own kind of account. Synthetic data only.
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StaffAndPatientAccountsIT {
    private static final String STAFF = "it.dual.doctor";
    private static final String EMAIL = "it.dual.person@example.org";
    private static final String MOBILE = "+919812300011";
    private static final String STAFF_PASSWORD = "Staff#Dual2026x";
    private static final String PATIENT_PASSWORD = "Patient#Dual2026x";
    private static final String OTP = "135790";

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired SecureHashService hashes;
    @Autowired UserAccountRepository users;
    @Autowired PasswordService passwords;
    @Autowired PlatformTransactionManager transactions;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    private TransactionTemplate tx;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("AUTH_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("moms.services.notification.enabled", () -> "false");
        registry.add("moms.security.otp-dev-log-code", () -> "true");
    }

    @Test
    void oneMobileAndEmailServeAStaffAccountAndAPatientAccount() throws Exception {
        tx = new TransactionTemplate(transactions);
        // A doctor's staff account, active, with a password and verified contacts.
        tx.executeWithoutResult(status -> {
            UserAccount staff = new UserAccount();
            staff.setUsername(STAFF);
            staff.setNormalizedUsername(STAFF);
            staff.setDisplayName("Dr Test Dual");
            staff.setEmail(EMAIL);
            staff.setNormalizedEmail(EMAIL);
            staff.setMobileNumber(MOBILE);
            staff.setNormalizedMobile(MOBILE);
            staff.setEmailVerified(true);
            staff.setMobileVerified(true);
            staff.setUserType(UserType.STAFF);
            staff.setAccountStatus(AccountStatus.ACTIVE);
            staff.setFirstLoginSetupRequired(false);
            staff.setPasswordLoginEnabled(true);
            staff.setOrganizationId(UUID.randomUUID());
            staff.setPrimaryHospitalId(UUID.randomUUID());
            staff = users.saveAndFlush(staff);
            passwords.setInitialPassword(staff, STAFF_PASSWORD, null);
        });

        // The same person registers in the Swastya app with the same mobile and email: allowed now.
        JsonNode otp = post("/api/v1/public/healthcare-consumers/registration/otp/request",
                Map.of("identifier", MOBILE, "channel", "SMS"), "Swastya", 202);
        setOtp("auth_consumer_registrations", "otp_hash", otp.path("challengeId").asText());
        JsonNode verified = post("/api/v1/public/healthcare-consumers/registration/otp/verify",
                Map.of("challengeId", otp.path("challengeId").asText(), "otp", OTP), "Swastya", 200);
        Map<String, Object> complete = new HashMap<>();
        complete.put("registrationToken", verified.path("registrationToken").asText());
        complete.put("username", "it.dual.patient");
        complete.put("firstName", "Test");
        complete.put("lastName", "Dual");
        complete.put("dateOfBirth", "1985-04-12");
        complete.put("gender", "FEMALE");
        complete.put("email", EMAIL);
        complete.put("preferredLanguage", "en");
        complete.put("timezone", "Asia/Kolkata");
        complete.put("password", PATIENT_PASSWORD);
        complete.put("confirmPassword", PATIENT_PASSWORD);
        complete.put("acceptedTerms", true);
        complete.put("termsVersion", "1");
        complete.put("acceptedPrivacyPolicy", true);
        complete.put("privacyPolicyVersion", "1");
        post("/api/v1/public/healthcare-consumers/registration/complete", complete, "Swastya", 201);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_user_accounts WHERE normalized_mobile = ?",
                Integer.class, MOBILE)).isEqualTo(2);

        // Each application signs in to its own account with the same mobile number.
        JsonNode portal = post("/api/v1/auth/password/login",
                Map.of("identifier", MOBILE, "password", STAFF_PASSWORD), "MOMS Web Portal", 200);
        assertThat(me(portal).path("username").asText()).isEqualTo(STAFF);
        JsonNode app = post("/api/v1/auth/password/login",
                Map.of("identifier", MOBILE, "password", PATIENT_PASSWORD), "Swastya", 200);
        assertThat(me(app).path("username").asText()).isEqualTo("it.dual.patient");

        // The patient area of the web portal ("Swastya Web") uses the same patient account and password as the app.
        JsonNode web = post("/api/v1/auth/password/login",
                Map.of("identifier", MOBILE, "password", PATIENT_PASSWORD), "Swastya Web", 200);
        assertThat(me(web).path("username").asText()).isEqualTo("it.dual.patient");
        // A patient-only account cannot use the staff web portal.
        post("/api/v1/auth/password/login", Map.of("identifier", "it.dual.patient", "password", PATIENT_PASSWORD), "MOMS Web Portal", 403);

        // The patient password does not open the staff account, and the staff password does not open the patient one.
        post("/api/v1/auth/password/login", Map.of("identifier", MOBILE, "password", PATIENT_PASSWORD), "MOMS Web Portal", 401);
        post("/api/v1/auth/password/login", Map.of("identifier", EMAIL, "password", STAFF_PASSWORD), "Swastya", 401);

        // OTP sign-in from the app reaches the patient account.
        JsonNode appOtp = post("/api/v1/auth/otp/request", Map.of("identifier", MOBILE), "Swastya", 202);
        setOtp("auth_otp_challenges", "code_hash", appOtp.path("challengeId").asText());
        JsonNode appSession = post("/api/v1/auth/otp/verify",
                Map.of("challengeId", appOtp.path("challengeId").asText(), "otp", OTP), "Swastya", 200);
        assertThat(meToken(appSession.path("tokens").path("accessToken").asText()).path("username").asText())
                .isEqualTo("it.dual.patient");

        // healthcare-consumer-service lookups: only the patient account, and only with a service token.
        String service = serviceToken();
        UUID patientUser = jdbc.queryForObject("SELECT id FROM auth_user_accounts WHERE normalized_username = 'it.dual.patient'", UUID.class);
        JsonNode contacts = getJson("/internal/patient-accounts/" + patientUser + "/verified-contacts", service, 200);
        assertThat(contacts.path("mobile").asText()).isEqualTo(MOBILE.substring(3)); // 10-digit national number
        assertThat(contacts.path("email").isNull() || contacts.path("email").isMissingNode()).isTrue();                       // email never verified by OTP
        UUID staffUser = jdbc.queryForObject("SELECT id FROM auth_user_accounts WHERE normalized_username = ?", UUID.class, STAFF);
        getJson("/internal/patient-accounts/" + staffUser + "/verified-contacts", service, 404);
        JsonNode byMobile = getJson("/internal/patient-accounts?mobile=" + MOBILE.substring(3), service, 200);
        assertThat(byMobile.path("accounts")).hasSize(1);
        assertThat(byMobile.path("accounts").get(0).path("userId").asText()).isEqualTo(patientUser.toString());
        assertThat(getJson("/internal/patient-accounts?email=" + EMAIL, service, 200).path("accounts")).isEmpty();
        // A patient's own token cannot use the internal lookup.
        HttpResponse<String> refused = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/internal/patient-accounts?mobile=" + MOBILE.substring(3))).header("Authorization", "Bearer "
                + appSession.path("tokens").path("accessToken").asText()).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(refused.statusCode()).isIn(401, 403);

        // A second patient account with the same mobile is still refused, with a clear message.
        JsonNode again = post("/api/v1/public/healthcare-consumers/registration/otp/request",
                Map.of("identifier", MOBILE, "channel", "SMS"), "Swastya", 409);
        assertThat(again.toString()).contains("Swastya account already exists");
    }

    private String serviceToken() {
        java.time.Instant now = java.time.Instant.now();
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
                .issuer("moms-platform").subject("healthcare-consumer-service").issuedAt(now).expiresAt(now.plusSeconds(120))
                .audience(java.util.List.of("moms-platform")).claim("tokenType", "SERVICE").claim("authorities", java.util.List.of("internal.service"))
                .claim("sid", UUID.randomUUID().toString()).build();
        return encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),
                claims)).getTokenValue();
    }

    private JsonNode getJson(String path, String bearer, int expected) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }

    private void setOtp(String table, String column, String challengeId) {
        jdbc.update("UPDATE " + table + " SET " + column + " = ? WHERE id = ?", hashes.hash(OTP), UUID.fromString(challengeId));
    }

    private JsonNode me(JsonNode tokens) throws Exception {
        return meToken(tokens.path("accessToken").asText());
    }

    private JsonNode meToken(String token) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/profile/me"))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private JsonNode post(String path, Object body, String application, int expected) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Device-Installation-ID", "it-dual-device")
                .header("X-Client-Application", application)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }
}

package com.tattvamedha.moms.administration.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 11: client mistakes get 4xx answers with a stable code and a friendly message, never a 500 or technical text.
 * Requires ADMINISTRATION_IT_DB_URL.
 */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorResponseIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("ADMINISTRATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    UUID tenant;
    UUID hospital;
    UUID nurse;

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
        nurse = staff(tenant, hospital, "Asha Rani");
    }

    private UUID staff(UUID tenantId, UUID hospitalId, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff(id,tenant_id,employee_code,first_name,last_name,display_name,staff_type,employment_type,joining_date,status,
                                  primary_hospital_id,created_at,updated_at)
                values (?,?,?,?,?,?,'NURSE','FULL_TIME',current_date - 30,'ACTIVE',?,now(),now())""",
                id, tenantId, "E" + id.toString().substring(0, 8), name.split(" ")[0], name.split(" ")[1], name, hospitalId);
        return id;
    }

    void assertFriendly(HttpResponse<String> r, int status, String code) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        JsonNode b = json.readTree(r.body());
        assertThat(b.path("code").asText()).isEqualTo(code);
        String text = b.path("detail").asText() + " " + b.path("message").asText() + " " + b.path("title").asText();
        assertThat(text).doesNotContainIgnoringCase("exception").doesNotContainIgnoringCase("sql")
                .doesNotContain("java.").doesNotContain("org.springframework").doesNotContain("UUID");
    }

    @Test
    void clientMistakesAreFourHundredsWithCodes() throws Exception {
        String admin = token(nurse, List.of("administration.staff.read", "administration.staff.manage"));
        assertFriendly(call("GET", "/api/v1/administration/staff/not-a-uuid", null, admin), 400, "INVALID_PARAMETER");
        assertFriendly(call("PUT", "/api/v1/administration/staff/" + nurse, "{not json", admin), 400, "MALFORMED_REQUEST");
        assertFriendly(call("PATCH", "/api/v1/administration/staff/" + nurse + "/hospital-assignments", "{}", admin), 405, "METHOD_NOT_ALLOWED");
        assertFriendly(call("GET", "/api/v1/administration/no-such-thing", null, admin), 404, "NOT_FOUND");
        assertFriendly(call("GET", "/api/v1/administration/staff/" + UUID.randomUUID(), null, admin), 404, "NOT_FOUND");
        assertFriendly(call("POST", "/api/v1/administration/staff/me/leaves", "{}", token(nurse, List.of())), 400, "VALIDATION_FAILED");
        HttpResponse<String> invalid = call("POST", "/api/v1/administration/staff/me/leaves", "{}", token(nurse, List.of()));
        JsonNode errors = json.readTree(invalid.body()).path("errors");
        assertThat(errors.isArray()).isTrue();
        assertThat(errors.get(0).path("field").asText()).isNotBlank();
        assertThat(errors.get(0).path("message").asText()).isNotBlank();
        assertFriendly(call("GET", "/api/v1/administration/staff/" + nurse, null, token(nurse, List.of("reports.read"))), 403, "ACCESS_DENIED");
    }

    @Test
    void clinicalStaffCanPickColleaguesWithoutStaffAdministrationRights() throws Exception {
        UUID doctor = staff(tenant, hospital, "Kiran Rao");
        jdbc.update("update staff set staff_type='DOCTOR' where id=?", doctor);
        UUID otherHospitalDoctor = staff(tenant, UUID.randomUUID(), "Neha Kapoor");
        jdbc.update("update staff set staff_type='DOCTOR' where id=?", otherHospitalDoctor);
        String nurseToken = token(nurse, List.of("admission.admit"));

        // The full staff list stays an administration function ...
        assertThat(call("GET", "/api/v1/administration/staff?staffType=DOCTOR", null, nurseToken).statusCode()).isEqualTo(403);
        // ... but the directory gives the names a nurse needs to choose the admitting doctor.
        HttpResponse<String> r = call("GET", "/api/v1/administration/staff/directory?staffType=DOCTOR", null, nurseToken);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        JsonNode content = json.readTree(r.body()).path("content");
        assertThat(content.size()).isEqualTo(1);
        assertThat(content.get(0).path("displayName").asText()).isEqualTo("Kiran Rao");
        // Only the picker facts: no contact or personal details, and nobody from another hospital.
        assertThat(r.body()).doesNotContain("workEmail", "mobile", "dateOfBirth", "Neha Kapoor");
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID staffId, List<String> authorities) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(issuer).audience(java.util.List.of("moms-platform"))
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("hospitalId", hospital.toString())
                .claim("authorities", authorities);
        if (staffId != null) claims.claim("staffId", staffId.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

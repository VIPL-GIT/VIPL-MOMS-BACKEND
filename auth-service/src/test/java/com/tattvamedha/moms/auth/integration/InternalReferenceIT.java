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
 * department-service asks auth-service whether a department is still referenced by role assignments or
 * primary departments before deleting it. Only service tokens may ask, and service tokens may ask nothing else.
 */
@EnabledIfEnvironmentVariable(named = "AUTH_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalReferenceIT {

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

    @Test
    void departmentReferencesAreVisibleToServiceTokensOnly() throws Exception {
        UUID department = UUID.randomUUID();
        String service = token("SERVICE", List.of("internal.service"));
        String path = "/internal/references/department/" + department;

        assertThat(get(path, service).path("references").asLong()).isZero();

        UUID user = UUID.randomUUID();
        UUID role = jdbc.queryForObject("SELECT id FROM auth_roles WHERE code = 'STAFF'", UUID.class);
        jdbc.update("""
                INSERT INTO auth_user_accounts (id, username, normalized_username, display_name, user_type, account_status,
                    primary_department_id, created_at, updated_at, version)
                VALUES (?, ?, ?, 'Ref IT', 'STAFF', 'ACTIVE', ?, now(), now(), 0)""",
                user, "ref." + user, "ref." + user, department);
        jdbc.update("""
                INSERT INTO auth_user_role_assignments (id, user_account_id, role_id, department_id, effective_from,
                    status, revoked_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'REVOKED', now(), now(), now())""",
                UUID.randomUUID(), user, role, department, OffsetDateTime.now().minusDays(3));

        // A revoked assignment is still history scoped to the department: it counts.
        assertThat(get(path, service).path("references").asLong()).isEqualTo(2);

        assertThat(status("/internal/references/unknown/" + department, service)).isEqualTo(404);
        // A user token, even with a valid signature, cannot use the internal contract.
        assertThat(status(path, token("ACCESS", List.of("users.read")))).isIn(401, 403);
        // A service token cannot reach user APIs.
        assertThat(status("/api/v1/admin/users", service)).isIn(401, 403);
        assertThat(status(path, null)).isEqualTo(401);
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

package com.tattvamedha.moms.department.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.department.exception.ServiceUnavailableException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.tattvamedha.moms.common.files.FileReferenceClient;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Phase 17: a department's picture in the central file store (mocked): set, replace (old retired), remove, refusals. */
@EnabledIfEnvironmentVariable(named = "DEPARTMENT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DepartmentImageIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("DEPARTMENT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @MockitoBean DepartmentReferenceClient references;
    @MockitoBean FileReferenceClient files;

    UUID tenant;
    UUID hospital;
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void scope() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
    }

    @Test
    void hospitalStaffWhoMayUpdateTheDepartmentChangeItsPicture() throws Exception {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into departments(id,tenant_id,hospital_id,department_code,department_name,department_type,status,created_at,updated_at)
                values (?,?,?,?,'Radiology','DIAGNOSTIC','ACTIVE',now(),now())""", id, tenant, hospital, "D" + System.nanoTime() % 1_000_000);
        String admin = token(List.of("department.read", "department.update"));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertThat(json.readTree(send("PUT", "/api/v1/departments/" + id + "/image", "{\"fileId\":\"" + first + "\"}", admin, 200)).path("imageFileId").asText())
                .isEqualTo(first.toString());
        verify(files).attach(any(), eq(first), eq("DEPARTMENT_IMAGE"), eq(id));
        send("PUT", "/api/v1/departments/" + id + "/image", "{\"fileId\":\"" + second + "\"}", admin, 200);
        verify(files).retire(any(), eq(first), eq(id));

        // Another hospital's administrator, or read-only staff: refused.
        UUID third = UUID.randomUUID();
        send("PUT", "/api/v1/departments/" + id + "/image", "{\"fileId\":\"" + third + "\"}",
                token(List.of("department.update"), tenant, UUID.randomUUID()), 403);
        send("PUT", "/api/v1/departments/" + id + "/image", "{\"fileId\":\"" + third + "\"}", token(List.of("department.read")), 403);
        verify(files, never()).attach(any(), eq(third), any(), any());

        JsonNode cleared = json.readTree(send("DELETE", "/api/v1/departments/" + id + "/image", null, admin, 200)).path("imageFileId");
        assertThat(cleared.isNull() || cleared.isMissingNode()).isTrue(); // empty fields are left out (6 Dec 2026)
        verify(files).retire(any(), eq(second), eq(id));
        assertThat(jdbc.queryForObject("select image_file_id from departments where id = ?", UUID.class, id)).isNull();
    }

    private String send(String method, String path, String body, String bearer, int expected) throws Exception {
        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body();
    }

    private String token(List<String> authorities) throws Exception {
        return token(authorities, tenant, hospital);
    }

    private String token(List<String> authorities, UUID tenantId, UUID hospitalId) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .audience(List.of("department-service")).claim("organizationId", tenantId.toString())
                .claim("hospitalId", hospitalId.toString()).claim("authorities", authorities).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

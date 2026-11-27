package com.tattvamedha.moms.tenant.integration;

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
import com.tattvamedha.moms.common.files.FileReferenceClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

/** Phase 17: an organisation's logo in the central file store (mocked): set, replace (old retired), remove, refusals. */
@EnabledIfEnvironmentVariable(named = "TENANT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TenantLogoIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("TENANT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean FileReferenceClient files;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;
    @Value("${moms.security.jwt-audience:tenant-service}") String audience;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    UUID tenant;

    private UUID organisation() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tenants(id,tenant_code,tenant_name,legal_name,timezone,currency,status,deleted,created_at,updated_at)
                values (?,?,'Logo Test Org','Logo Test Org Pvt Ltd','Asia/Kolkata','INR','ACTIVE',false,now(),now())""",
                id, "L" + id.toString().substring(0, 12));
        return id;
    }

    @Test
    void ownAdministratorsChangeTheLogoOthersCannot() throws Exception {
        UUID org = organisation();
        UUID other = organisation();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        tenant = org;
        String admin = token(null, List.of("tenant.read", "tenant.update"));

        JsonNode set = expect(call("PUT", "/api/v1/tenants/" + org + "/logo", "{\"fileId\":\"" + first + "\"}", admin), 200);
        assertThat(set.path("logoFileId").asText()).isEqualTo(first.toString());
        verify(files).attach(any(), eq(first), eq("TENANT_LOGO"), eq(org));

        JsonNode replaced = expect(call("PUT", "/api/v1/tenants/" + org + "/logo", "{\"fileId\":\"" + second + "\"}", admin), 200);
        assertThat(replaced.path("logoFileId").asText()).isEqualTo(second.toString());
        verify(files).retire(any(), eq(first), eq(org));
        assertThat(expect(call("GET", "/api/v1/tenants/" + org, null, admin), 200).path("logoFileId").asText()).isEqualTo(second.toString());

        // Another organisation's administrator, or someone who may only read: refused, nothing reaches the file store.
        UUID third = UUID.randomUUID();
        assertThat(call("PUT", "/api/v1/tenants/" + other + "/logo", "{\"fileId\":\"" + third + "\"}", admin).statusCode()).isEqualTo(403);
        assertThat(call("PUT", "/api/v1/tenants/" + org + "/logo", "{\"fileId\":\"" + third + "\"}", token(null, List.of("tenant.read"))).statusCode()).isEqualTo(403);
        verify(files, never()).attach(any(), eq(third), any(), any());

        JsonNode removed = expect(call("DELETE", "/api/v1/tenants/" + org + "/logo", null, admin), 200);
        assertThat(removed.path("logoFileId").isNull() || removed.path("logoFileId").isMissingNode()).isTrue();
        verify(files).retire(any(), eq(second), eq(org));
    }

    private JsonNode expect(HttpResponse<String> response, int expected) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
        return json.readTree(response.body());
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
                .issuer(issuer)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .audience(List.of(audience))
                .claim("authorities", authorities);
        if (staffId != null) claims.claim("staffId", staffId.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

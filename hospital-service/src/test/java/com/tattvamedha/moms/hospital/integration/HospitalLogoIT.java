package com.tattvamedha.moms.hospital.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.hospital.integration.reference.FacilityReferenceClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Hospital logos in the central file store (mocked): set, replace (old retired), remove, refusals. */
@EnabledIfEnvironmentVariable(named = "HOSPITAL_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HospitalLogoIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("HOSPITAL_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.services.tenant.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer}") String issuer;
    @Value("${moms.security.jwt-audience}") String audience;

    @MockitoBean FacilityReferenceClient references;
    @MockitoBean FileReferenceClient files;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    private UUID hospital(UUID tenant) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into hospitals(id,tenant_id,hospital_code,hospital_name,hospital_type,timezone,status,deleted,created_at,updated_at,version)
                values (?,?,?,'Logo Test Hospital','GENERAL','Asia/Kolkata','ACTIVE',false,now(),now(),0)""",
                id, tenant, "L-" + id.toString().substring(0, 8));
        return id;
    }

    @Test
    void setReplaceRemoveAndRefuse() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID h = hospital(tenant);
        String admin = token(tenant, h, List.of("hospital.read", "hospital.update"));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        JsonNode set = expect(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + first + "\"}", admin), 200);
        assertThat(set.path("logoFileId").asText()).isEqualTo(first.toString());
        verify(files).attach(any(), eq(first), eq("HOSPITAL_LOGO"), eq(h));

        JsonNode replaced = expect(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + second + "\"}", admin), 200);
        assertThat(replaced.path("logoFileId").asText()).isEqualTo(second.toString());
        verify(files).retire(any(), eq(first), eq(h));

        // The names endpoint (used by the portal header) carries the logo id.
        JsonNode names = expect(call("GET", "/api/v1/hospitals/names?ids=" + h, null, token(tenant, h, List.of("appointment.consult"))), 200);
        assertThat(names.get(0).path("logoFileId").asText()).isEqualTo(second.toString());

        // Without update authority, or from another branch: refused; nothing reaches the file store.
        UUID third = UUID.randomUUID();
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + third + "\"}",
                token(tenant, h, List.of("hospital.read"))).statusCode()).isEqualTo(403);
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + third + "\"}",
                token(tenant, UUID.randomUUID(), List.of("hospital.update"))).statusCode()).isEqualTo(403);
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + third + "\"}",
                token(UUID.randomUUID(), null, List.of("hospital.update"))).statusCode()).isIn(403, 404);
        verify(files, never()).attach(any(), eq(third), any(), any());

        // A file the store rejects (wrong record) leaves the logo unchanged.
        UUID foreign = UUID.randomUUID();
        when(files.attach(any(), eq(foreign), eq("HOSPITAL_LOGO"), eq(h)))
                .thenThrow(new BusinessRuleException("FILE_WRONG_RECORD", "This file was uploaded for a different record."));
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/logo", "{\"fileId\":\"" + foreign + "\"}", admin).statusCode()).isEqualTo(422);
        assertThat(jdbc.queryForObject("select logo_file_id from hospitals where id=?", UUID.class, h)).isEqualTo(second);

        JsonNode removed = expect(call("DELETE", "/api/v1/hospitals/" + h + "/logo", null, admin), 200);
        assertThat(removed.path("logoFileId").isNull() || removed.path("logoFileId").isMissingNode()).isTrue();
        verify(files).retire(any(), eq(second), eq(h));
    }

    private JsonNode expect(HttpResponse<String> response, int expected) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
        return json.readTree(response.body());
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID tenant, UUID hospital, List<String> authorities) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience(List.of(audience))
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("authorities", authorities);
        if (hospital != null) claims.claim("hospitalId", hospital.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

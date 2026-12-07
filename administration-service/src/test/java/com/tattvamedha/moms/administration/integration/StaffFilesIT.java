package com.tattvamedha.moms.administration.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.files.FileReferenceClient.FileRef;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Staff photographs and staff documents linked to the central file store (records-service, mocked here): own photo,
 * manager-set photo, replace retires the old file, documents carry the stored file and retire it on delete, and
 * a colleague without staff-management authority is refused.
 */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StaffFilesIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("ADMINISTRATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean FileReferenceClient fileRefs;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    UUID tenant;
    UUID hospital;
    UUID nurse;
    UUID colleague;

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
        nurse = staff("Asha Rani");
        colleague = staff("Ravi Kumar");
        when(fileRefs.attach(any(), any(), anyString(), any())).thenAnswer(inv -> new FileRef(inv.getArgument(1),
                inv.getArgument(2), inv.getArgument(3), "registration.pdf", "application/pdf", 1234, "abc", null, null, "ATTACHED"));
    }

    private UUID staff(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff(id,tenant_id,employee_code,first_name,last_name,display_name,staff_type,employment_type,joining_date,status,
                                  primary_hospital_id,created_at,updated_at)
                values (?,?,?,?,?,?,'NURSE','FULL_TIME',current_date - 30,'ACTIVE',?,now(),now())""",
                id, tenant, "E" + id.toString().substring(0, 8), name.split(" ")[0], name.split(" ")[1], name, hospital);
        return id;
    }

    @Test
    void ownAndManagedPhotos() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String self = token(nurse, List.of());

        // A staff member may set their own photo without management authority.
        JsonNode set = send("PUT", "/api/v1/administration/staff/" + nurse + "/photo", "{\"fileId\":\"" + first + "\"}", self, 200);
        assertThat(set.path("photoFileId").asText()).isEqualTo(first.toString());
        verify(fileRefs).attach(any(), eq(first), eq("STAFF_PHOTO"), eq(nurse));

        // ...but not a colleague's.
        assertThat(call("PUT", "/api/v1/administration/staff/" + colleague + "/photo", "{\"fileId\":\"" + second + "\"}", self).statusCode())
                .isEqualTo(403);
        verify(fileRefs, never()).attach(any(), eq(second), any(), any());

        // A manager replaces it: the previous file is retired.
        String manager = token(colleague, List.of("administration.staff.manage", "administration.staff.read"));
        JsonNode replaced = send("PUT", "/api/v1/administration/staff/" + nurse + "/photo", "{\"fileId\":\"" + second + "\"}", manager, 200);
        assertThat(replaced.path("photoFileId").asText()).isEqualTo(second.toString());
        verify(fileRefs).retire(any(), eq(first), eq(nurse));

        // Removing clears it and retires the file.
        JsonNode removed = send("DELETE", "/api/v1/administration/staff/" + nurse + "/photo", null, self, 200);
        assertThat(removed.path("photoFileId").isNull() || removed.path("photoFileId").isMissingNode()).isTrue();
        verify(fileRefs).retire(any(), eq(second), eq(nurse));
        assertThat(jdbc.queryForObject("select photo_file_id from staff where id=?", UUID.class, nurse)).isNull();
    }

    @Test
    void documentsCarryTheStoredFile() throws Exception {
        String manager = token(colleague, List.of("administration.staff.manage", "administration.staff.read"));
        UUID file = UUID.randomUUID();
        JsonNode doc = send("POST", "/api/v1/administration/staff/" + nurse + "/documents", """
                {"documentType":"NURSING_REGISTRATION","documentName":"Nursing council registration","fileId":"%s"}""".formatted(file),
                manager, 200);
        assertThat(doc.path("storageKey").asText()).isEqualTo("file:" + file);
        assertThat(doc.path("fileName").asText()).isEqualTo("registration.pdf");
        verify(fileRefs).attach(any(), eq(file), eq("STAFF_DOCUMENT"), eq(nurse));

        // Editing the details without a new file keeps the stored file.
        String docId = doc.path("id").asText();
        JsonNode edited = send("PUT", "/api/v1/administration/staff/" + nurse + "/documents/" + docId, """
                {"documentType":"NURSING_REGISTRATION","documentName":"Nursing council registration 2026","verified":true}""",
                manager, 200);
        assertThat(edited.path("storageKey").asText()).isEqualTo("file:" + file);
        assertThat(edited.path("fileName").asText()).isEqualTo("registration.pdf");

        // Replacing the file retires the old one.
        UUID newer = UUID.randomUUID();
        JsonNode replaced = send("PUT", "/api/v1/administration/staff/" + nurse + "/documents/" + docId, """
                {"documentType":"NURSING_REGISTRATION","documentName":"Nursing council registration 2026","fileId":"%s"}""".formatted(newer),
                manager, 200);
        assertThat(replaced.path("storageKey").asText()).isEqualTo("file:" + newer);
        verify(fileRefs).retire(any(), eq(file), eq(nurse));

        // Without management authority: refused.
        assertThat(call("POST", "/api/v1/administration/staff/" + nurse + "/documents",
                "{\"documentType\":\"OTHER\",\"documentName\":\"x\",\"fileId\":\"" + UUID.randomUUID() + "\"}",
                token(nurse, List.of("administration.staff.read"))).statusCode()).isEqualTo(403);

        // Deleting the record retires the stored file.
        assertThat(call("DELETE", "/api/v1/administration/staff/" + nurse + "/documents/" + docId, null, manager).statusCode()).isEqualTo(204);
        verify(fileRefs).retire(any(), eq(newer), eq(nurse));
    }

    private JsonNode send(String method, String path, String body, String bearer, int expected) throws Exception {
        HttpResponse<String> r = call(method, path, body, bearer);
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return json.readTree(r.body());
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

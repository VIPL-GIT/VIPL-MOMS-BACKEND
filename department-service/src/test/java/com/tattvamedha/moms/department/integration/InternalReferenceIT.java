package com.tattvamedha.moms.department.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.department.repository.DepartmentLocationMappingRepository;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The reference check hospital-service calls before permanently deleting a service location. */
@EnabledIfEnvironmentVariable(named = "DEPARTMENT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalReferenceIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("DEPARTMENT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Value("${moms.security.jwt-secret}") String secret;
    @MockitoBean DepartmentLocationMappingRepository mappings;

    @Test
    void serviceTokensGetTheMappingCountAndUserTokensAreRejected() throws Exception {
        UUID location = UUID.randomUUID();
        when(mappings.countByServiceLocationId(eq(location))).thenReturn(3L);

        HttpResponse<String> service = get("/api/v1/departments/internal/references/service-locations/" + location,
                token(List.of("internal.service")));
        assertThat(service.statusCode()).isEqualTo(200);
        assertThat(service.body()).contains("\"references\":3");

        HttpResponse<String> user = get("/api/v1/departments/internal/references/service-locations/" + location,
                token(List.of("department.read")));
        assertThat(user.statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> get(String path, String bearer) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(List<String> authorities) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .audience(List.of("department-service")).claim("tokenType", "SERVICE").claim("authorities", authorities).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

package com.tattvamedha.moms.records;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.ByteArrayOutputStream;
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

/**
 * Phase 17 regression (found in live testing): a file over the server's fixed upload ceiling answered 500 "We
 * couldn't complete your request". It must be a plain 413. Runs on a real embedded Tomcat (MockMvc skips the
 * servlet multipart limits) with the ceiling lowered to 1 MB.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class UploadCeilingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("spring.servlet.multipart.max-file-size", () -> "1MB");
        r.add("spring.servlet.multipart.max-request-size", () -> "8MB");
        r.add("server.tomcat.max-swallow-size", () -> "-1");
        try {
            String root = java.nio.file.Files.createTempDirectory("moms-ceiling-it").toString();
            r.add("moms.files.storage-root", () -> root);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @LocalServerPort int port;
    @Value("${moms.security.jwt-secret:${MOMS_JWT_SECRET:MOMS-Development-Secret-Key-Must-Be-At-Least-32-Bytes}}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;

    @Test
    void aFileOverTheServerCeilingIsAPlain413() throws Exception {
        UUID tenant = UUID.randomUUID();
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString()).issuer(issuer).audience(List.of("moms-platform"))
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("organizationId", tenant.toString()).claim("hospitalId", UUID.randomUUID().toString())
                .claim("authorities", List.of("healthcare.consumer.update")).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));

        String boundary = "----moms" + System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"category\"\r\n\r\nPATIENT_PHOTO\r\n").getBytes());
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"ownerId\"\r\n\r\n" + UUID.randomUUID() + "\r\n").getBytes());
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes());
        body.writeBytes(new byte[2 * 1024 * 1024]);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes());

        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/files"))
                .header("Authorization", "Bearer " + jwt.serialize())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(413);
        assertThat(r.body()).contains("FILE_TOO_LARGE").contains("This file exceeds the allowed upload size.");
    }
}

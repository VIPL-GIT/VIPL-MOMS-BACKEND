package com.tattvamedha.moms.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpServer;

/** A downstream answer larger than one buffer (sent chunked) must reach the browser complete. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "MOMS_ENVIRONMENT=local"
})
class LargeResponseProxyTest {

    static final String BODY;
    static final HttpServer DOWNSTREAM;
    static final java.util.concurrent.atomic.AtomicInteger HITS = new java.util.concurrent.atomic.AtomicInteger();
    /** Status the fake auth-service answers to the session check (200 active, 401 signed out, 500 broken). */
    static final java.util.concurrent.atomic.AtomicInteger VALIDATE_STATUS = new java.util.concurrent.atomic.AtomicInteger(200);
    static final java.util.concurrent.atomic.AtomicInteger WRITES = new java.util.concurrent.atomic.AtomicInteger();

    static {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < 60; i++) {
            b.append(i == 0 ? "" : ",").append("{\"id\":\"").append(i).append("\",\"name\":\"Role number ").append(i)
                    .append("\",\"description\":\"Administration-managed hospital operations role with a long description\"}");
        }
        BODY = b.append(']').toString();
        try {
            DOWNSTREAM = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            // Every fake answer drains the request and says "Connection: close". The JDK test server may drop an
            // idle keep-alive socket at any time; on Windows the gateway then wrote the next request into that dead
            // socket ("An established connection was aborted") and the test saw a 500 that real services never cause.
            DOWNSTREAM.createContext("/api/v1/auth/sessions/current/validate", exchange -> {
                exchange.getRequestBody().readAllBytes();
                exchange.getResponseHeaders().add("Connection", "close");
                exchange.sendResponseHeaders(VALIDATE_STATUS.get(), -1);
                exchange.close();
            });
            DOWNSTREAM.createContext("/api/v1/departments", exchange -> {
                exchange.getRequestBody().readAllBytes();
                if (!"GET".equals(exchange.getRequestMethod())) {
                    WRITES.incrementAndGet();
                }
                exchange.getResponseHeaders().add("Connection", "close");
                exchange.sendResponseHeaders(exchange.getRequestMethod().equals("GET") ? 200 : 201, -1);
                exchange.close();
            });
            DOWNSTREAM.createContext("/", exchange -> {
                HITS.incrementAndGet();
                exchange.getRequestBody().readAllBytes();
                exchange.getResponseHeaders().add("Connection", "close");
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.getResponseHeaders().add("Vary", "Origin");
                exchange.getResponseHeaders().add("X-Authz-Stamp", "abc");
                exchange.sendResponseHeaders(200, 0); // 0 = chunked
                try (OutputStream out = exchange.getResponseBody()) {
                    byte[] bytes = BODY.getBytes(StandardCharsets.UTF_8);
                    for (int off = 0; off < bytes.length; off += 4096) {
                        out.write(bytes, off, Math.min(4096, bytes.length - off));
                        out.flush();
                    }
                }
            });
            DOWNSTREAM.start();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void route(DynamicPropertyRegistry registry) {
        String p = "spring.cloud.gateway.server.webflux.routes[0].";
        registry.add(p + "id", () -> "big");
        registry.add("moms.security.jwt.public-jwks", () -> new com.nimbusds.jose.jwk.JWKSet(SIGNING.toPublicJWK()).toString());
        registry.add("moms.security.jwt.jwks-uri", () -> "");
        registry.add(p + "uri", () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        registry.add(p + "predicates[0]", () -> "Path=/api/v1/access/roles,/api/v1/departments");
        registry.add("moms.security.session-check.auth-service-url", () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        // No connection reuse towards the fake server in this test: even with "Connection: close" a pooled socket
        // that the JDK test server had already dropped was occasionally reused on Windows, and the proxied write
        // came back as a 500 (seen once on the developer PC in aRefreshedTokenIsNotLockedOutByAnEarlierRejection).
        // Production keeps the normal pool; real services do not drop sockets this way.
        registry.add("spring.cloud.gateway.server.webflux.httpclient.pool.type", () -> "DISABLED");
    }

    @AfterAll
    static void stop() {
        DOWNSTREAM.stop(0);
    }

    @LocalServerPort
    int port;

    /** Test-only RSA key standing in for auth-service's signing key (6 Dec 2026: user tokens are RS256). */
    static final com.nimbusds.jose.jwk.RSAKey SIGNING;

    static {
        try {
            SIGNING = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("gw-test").generate();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Signed like the auth service's access tokens (RS256, issuer and audience, with a session ID). */
    static String token() throws Exception {
        return token(java.util.UUID.randomUUID().toString(), 0);
    }

    static String token(String sessionId, int variant) throws Exception {
        com.nimbusds.jwt.JWTClaimsSet claims = new com.nimbusds.jwt.JWTClaimsSet.Builder()
                .subject(java.util.UUID.randomUUID().toString())
                .issuer("moms-auth-service").audience("moms-platform")
                .claim("sessionId", sessionId)
                .jwtID(java.util.UUID.randomUUID().toString())
                .claim("variant", variant)
                .issueTime(new java.util.Date())
                .expirationTime(new java.util.Date(System.currentTimeMillis() + 600_000))
                .build();
        com.nimbusds.jwt.SignedJWT jwt = new com.nimbusds.jwt.SignedJWT(
                new com.nimbusds.jose.JWSHeader.Builder(com.nimbusds.jose.JWSAlgorithm.RS256).keyID(SIGNING.getKeyID()).build(), claims);
        jwt.sign(new com.nimbusds.jose.crypto.RSASSASigner(SIGNING));
        return jwt.serialize();
    }

    int call(String method, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/departments"))
                .header("Authorization", bearer);
        b = "GET".equals(method) ? b.GET() : b.method(method, HttpRequest.BodyPublishers.ofString("{}"));
        return HttpClient.newHttpClient().send(b.header("Content-Type", "application/json").build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void signedOutSessionCannotChangeDataEvenWhileReadsAreCached() throws Exception {
        String sessionId = java.util.UUID.randomUUID().toString();
        String bearer = "Bearer " + token(sessionId, 1);
        VALIDATE_STATUS.set(200);
        WRITES.set(0);
        assertThat(call("GET", bearer)).isEqualTo(200);   // session cached as active
        VALIDATE_STATUS.set(401);                          // signed out from another device
        assertThat(call("POST", bearer)).isEqualTo(401);  // writes are always checked live
        assertThat(call("POST", bearer)).isEqualTo(401);
        assertThat(WRITES.get()).isZero();
        VALIDATE_STATUS.set(200);
    }

    @Test
    void writesAreRefusedWhenTheSessionCannotBeChecked() throws Exception {
        String bearer = "Bearer " + token(java.util.UUID.randomUUID().toString(), 2);
        VALIDATE_STATUS.set(500);
        WRITES.set(0);
        assertThat(call("POST", bearer)).isEqualTo(503);
        assertThat(WRITES.get()).isZero();
        assertThat(call("GET", bearer)).isEqualTo(200);   // reads stay available (fail-open for reads only)
        VALIDATE_STATUS.set(200);
    }

    @Test
    void aRefreshedTokenIsNotLockedOutByAnEarlierRejection() throws Exception {
        String sessionId = java.util.UUID.randomUUID().toString();
        VALIDATE_STATUS.set(401);
        assertThat(call("GET", "Bearer " + token(sessionId, 3))).isEqualTo(401);
        VALIDATE_STATUS.set(200);                          // the session is in fact active; refresh gave a new token
        assertThat(call("GET", "Bearer " + token(sessionId, 4))).isEqualTo(200);
        assertThat(call("POST", "Bearer " + token(sessionId, 4))).isEqualTo(201);
    }

    @Test
    void largeChunkedResponseIsDeliveredWholeAndForwardedOnce() throws Exception {
        VALIDATE_STATUS.set(200);
        String bearer = "Bearer " + token();
        for (int i = 0; i < 3; i++) {
            HITS.set(0);
            HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/v1/access/roles?tenantId=" + java.util.UUID.randomUUID()))
                    .header("Origin", "http://localhost:5173").header("Authorization", bearer).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(r.statusCode()).isEqualTo(200);
            assertThat(r.body()).isEqualTo(BODY);
            assertThat(HITS.get()).isEqualTo(1);
            // Security headers are present exactly once (6 Dec 2026).
            for (String h : java.util.List.of("X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy",
                    "Content-Security-Policy", "Permissions-Policy")) {
                assertThat(r.headers().allValues(h)).as(h).hasSize(1);
            }
            assertThat(r.headers().firstValue("Referrer-Policy")).hasValue("no-referrer");
        }
    }
}

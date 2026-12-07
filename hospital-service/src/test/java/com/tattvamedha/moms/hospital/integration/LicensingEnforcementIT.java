package com.tattvamedha.moms.hospital.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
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
 * hospital-service asks for a licence before a hospital exists and before one is reactivated, passes tenant-service's
 * refusal on unchanged, refuses when licensing cannot be reached, and releases licences only from closed hospitals.
 * tenant-service is replaced by a small stand-in with 3 licences; tenant-service's own LicensingIT covers the rules.
 */
@EnabledIfEnvironmentVariable(named = "HOSPITAL_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LicensingEnforcementIT {

    static final int LIMIT = 3;
    static final Set<String> held = ConcurrentHashMap.newKeySet();
    static final List<String> calls = new CopyOnWriteArrayList<>();
    static volatile boolean down = false;
    static HttpServer licensing;

    static {
        try {
            licensing = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            licensing.createContext("/", LicensingEnforcementIT::handle);
            licensing.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterAll
    static void stop() {
        licensing.stop(0);
    }

    static synchronized void handle(HttpExchange x) throws IOException {
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = x.getRequestURI().getPath();
        String auth = x.getRequestHeaders().getFirst("Authorization");
        String payload = auth == null ? "" : new String(Base64.getUrlDecoder().decode(auth.substring(7).split("\\.")[1]), StandardCharsets.UTF_8);
        calls.add(x.getRequestMethod() + " " + path + " service=" + payload.contains("\"SERVICE\""));
        if (down) {
            reply(x, 503, "{\"code\":\"DOWN\"}");
            return;
        }
        if (path.equals("/api/v1/internal/licensing/allocations")) {
            String hospital = field(body, "hospitalId");
            if (held.contains(hospital)) {
                reply(x, 200, allocation(hospital, false));
            } else if (held.size() >= LIMIT) {
                reply(x, 409, "{\"code\":\"LICENSES_EXHAUSTED\",\"detail\":\"Your organisation has utilized all 3 purchased hospital licenses. "
                        + "Please purchase additional licenses or contact your service provider.\"}");
            } else {
                held.add(hospital);
                reply(x, 200, allocation(hospital, true));
            }
        } else if (path.equals("/api/v1/internal/licensing/allocations/release")) {
            reply(x, 200, "{\"released\":" + held.remove(field(body, "hospitalId")) + "}");
        } else if (path.startsWith("/api/v1/internal/licensing/hospitals/")) {
            String hospital = path.substring(path.lastIndexOf('/') + 1);
            reply(x, 200, "{\"licensed\":" + held.contains(hospital) + "}");
        } else {
            reply(x, 404, "{}");
        }
    }

    static String allocation(String hospital, boolean created) {
        return "{\"allocationId\":\"" + UUID.randomUUID() + "\",\"licenseId\":\"" + UUID.randomUUID() + "\",\"licenseNumber\":1,\"subscriptionId\":\""
                + UUID.randomUUID() + "\",\"hospitalId\":\"" + hospital + "\",\"created\":" + created + "}";
    }

    static String field(String body, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    static void reply(HttpExchange x, int status, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(status, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("HOSPITAL_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.services.tenant.enabled", () -> "false");
        r.add("moms.licensing.enforcement.enabled", () -> "true");
        r.add("moms.licensing.base-url", () -> "http://127.0.0.1:" + licensing.getAddress().getPort());
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer}") String issuer;
    @Value("${moms.security.jwt-audience}") String audience;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void hospitalsNeedLicencesAndReleasesNeedClosedHospitals() throws Exception {
        UUID tenant = UUID.randomUUID();
        String admin = token(tenant, List.of("hospital.create", "hospital.read", "hospital.update", "hospital.status.update", "hospital.license.release"));
        String suffix = Long.toString(System.nanoTime() % 100000);

        // Three hospitals take the three licences.
        String[] ids = new String[3];
        for (int i = 0; i < 3; i++) {
            ids[i] = send("POST", "/api/v1/hospitals", create(tenant, "H" + i + suffix), admin, 201).path("id").asText();
        }
        assertThat(held).hasSize(3);
        assertThat(calls).allMatch(c -> c.endsWith("service=true")); // service tokens, never the user's token
        int before = jdbc.queryForObject("select count(*) from hospitals where tenant_id = ?", Integer.class, tenant);

        // The fourth is refused with tenant-service's message, and nothing is saved.
        JsonNode refused = send("POST", "/api/v1/hospitals", create(tenant, "H4" + suffix), admin, 409);
        assertThat(refused.path("code").asText()).isEqualTo("LICENSES_EXHAUSTED");
        assertThat(refused.toString()).contains("utilized all 3 purchased hospital licenses");
        assertThat(jdbc.queryForObject("select count(*) from hospitals where tenant_id = ?", Integer.class, tenant)).isEqualTo(before);

        // The licence page of a hospital.
        assertThat(get("/api/v1/hospitals/" + ids[0] + "/license", admin).path("licensed").asBoolean()).isTrue();

        // Releasing needs a closed hospital; deactivating alone keeps the licence.
        JsonNode notClosed = send("POST", "/api/v1/hospitals/" + ids[0] + "/license/release", Map.of("reason", "x"), admin, 409);
        assertThat(notClosed.path("code").asText()).isEqualTo("HOSPITAL_NOT_CLOSED");
        send("PATCH", "/api/v1/hospitals/" + ids[0] + "/status", Map.of("status", "CLOSED", "reason", "Merged into main campus"), admin, 200);
        assertThat(held).contains(ids[0]);
        send("POST", "/api/v1/hospitals/" + ids[0] + "/license/release", Map.of("reason", "Branch closed for good"), admin, 200);
        assertThat(held).doesNotContain(ids[0]);
        assertThat(jdbc.queryForObject("select count(*) from hospitals where id = ?::uuid", Integer.class, ids[0])).isEqualTo(1); // records kept

        // The freed licence goes to a new hospital; reactivating the closed one is then refused (no licence left).
        send("POST", "/api/v1/hospitals", create(tenant, "H5" + suffix), admin, 201);
        JsonNode reactivate = send("PATCH", "/api/v1/hospitals/" + ids[0] + "/status", Map.of("status", "ACTIVE", "reason", "Reopened"), admin, 409);
        assertThat(reactivate.path("code").asText()).isEqualTo("LICENSES_EXHAUSTED");
        assertThat(jdbc.queryForObject("select status from hospitals where id = ?::uuid", String.class, ids[0])).isEqualTo("CLOSED");

        // Only holders of the release permission may release.
        String noRelease = token(tenant, List.of("hospital.read", "hospital.status.update"));
        send("POST", "/api/v1/hospitals/" + ids[1] + "/license/release", Map.of("reason", "x"), noRelease, 403);

        // Licensing unreachable: creation is refused, never allowed without a check.
        down = true;
        try {
            JsonNode unavailable = send("POST", "/api/v1/hospitals", create(tenant, "H6" + suffix), admin, 503);
            assertThat(unavailable.path("code").asText()).isEqualTo("LICENSING_UNAVAILABLE");
        } finally {
            down = false;
        }

        // Another organisation's administrator cannot create a hospital in this organisation.
        send("POST", "/api/v1/hospitals", create(tenant, "H7" + suffix), token(UUID.randomUUID(), List.of("hospital.create")), 403);
    }

    private static Map<String, Object> create(UUID tenant, String code) {
        return Map.of("tenantId", tenant.toString(), "hospitalCode", code, "hospitalName", "Hospital " + code, "hospitalType", "GENERAL",
                "timezone", "Asia/Kolkata");
    }

    private JsonNode get(String path, String bearer) throws Exception {
        HttpResponse<String> r = raw("GET", path, null, bearer);
        assertThat(r.statusCode()).as(path + " -> " + r.body()).isEqualTo(200);
        return json.readTree(r.body());
    }

    private JsonNode send(String method, String path, Object body, String bearer, int expected) throws Exception {
        HttpResponse<String> r = raw(method, path, json.writeValueAsString(body), bearer);
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body() == null || r.body().isBlank() ? json.createObjectNode() : json.readTree(r.body());
    }

    private HttpResponse<String> raw(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID tenant, List<String> authorities) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString()).issuer(issuer).audience(List.of(audience)).issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600))).claim("organizationId", tenant.toString())
                .claim("authorities", authorities).claim("displayName", "Org Admin").build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

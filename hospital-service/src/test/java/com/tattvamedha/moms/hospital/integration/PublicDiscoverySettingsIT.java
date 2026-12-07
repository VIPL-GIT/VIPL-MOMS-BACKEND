package com.tattvamedha.moms.hospital.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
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

/**
 * Public listing and online-booking settings: nothing public by default, every layer must allow it, only authorised
 * staff of the right organisation/branch can change it, contacts only when published, changes audited, and the
 * internal facility list is service-token only.
 */
@EnabledIfEnvironmentVariable(named = "HOSPITAL_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicDiscoverySettingsIT {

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

    private UUID hospital(UUID tenant, String name, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into hospitals(id,tenant_id,hospital_code,hospital_name,hospital_type,timezone,status,deleted,created_at,updated_at,version,mobile,email)
                values (?,?,?,?,'MULTISPECIALTY','Asia/Kolkata',?,false,now(),now(),0,'9999999999','private@example.test')""",
                id, tenant, "P-" + id.toString().substring(0, 8), name, status);
        jdbc.update("""
                insert into hospital_addresses(id,hospital_id,address_line1,city,state,country,postal_code,latitude,longitude,primary_address,active,created_at,updated_at)
                values (?,?,'1 Test Road','Hyderabad','Telangana','India','500001',17.385,78.4867,true,true,now(),now())""", UUID.randomUUID(), id);
        return id;
    }

    private List<String> ids(JsonNode list) {
        return list.valueStream().map(n -> n.path("hospitalId").asText()).toList();
    }

    @Test
    void layeredPublicationAndBookingSettings() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID h = hospital(tenant, "Discovery Test Hospital", "ACTIVE");
        UUID inactive = hospital(tenant, "Discovery Inactive Hospital", "SUSPENDED");
        String admin = token(tenant, null, List.of("hospital.read", "hospital.profile.manage", "tenant.configuration.manage"));
        String service = token(null, null, List.of("internal.service"));

        // Nothing is public by default.
        JsonNode profile = expect(call("GET", "/api/v1/hospitals/" + h + "/public-profile", null, admin), 200);
        assertThat(profile.path("listed").asBoolean()).isFalse();
        assertThat(profile.path("effective").path("listed").asBoolean()).isFalse();
        assertThat(ids(expect(call("GET", "/api/v1/internal/discovery/facilities", null, service), 200))).doesNotContain(h.toString());

        // Hospital listed + booking on, but the organisation has not switched discovery on: still not public.
        String body = """
                {"listed":true,"onlineBookingEnabled":true,"onlinePaymentEnabled":true,"paymentRequired":false,
                 "showContacts":false,"branchName":"Banjara Hills","locality":"Road No. 12","about":"Test hospital",
                 "facilities":["Pharmacy","Lab, 24x7"],"publicPhone":"+91 40 1234 5678","publicEmail":"care@example.test",
                 "cancellationPolicy":"Cancel up to 2 hours before."}""";
        JsonNode saved = expect(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", body, admin), 200);
        assertThat(saved.path("listed").asBoolean()).isTrue();
        assertThat(saved.path("publishedAt").isNull()).isFalse();
        assertThat(saved.path("effective").path("listed").asBoolean()).isFalse();
        assertThat(saved.path("facilities").size()).isEqualTo(2);
        assertThat(ids(expect(call("GET", "/api/v1/internal/discovery/facilities", null, service), 200))).doesNotContain(h.toString());

        // Organisation switches discovery on, but not online booking: listed, not bookable.
        JsonNode org = expect(call("PUT", "/api/v1/hospitals/public-settings/organisation",
                "{\"discoveryEnabled\":true,\"onlineBookingAllowed\":false,\"onlinePaymentAllowed\":true}", admin), 200);
        assertThat(org.path("onlinePaymentAllowed").asBoolean()).isFalse(); // payment needs booking
        JsonNode effective = expect(call("GET", "/api/v1/internal/discovery/facilities/" + h + "/booking", null, service), 200);
        assertThat(effective.path("listed").asBoolean()).isTrue();
        assertThat(effective.path("onlineBooking").asBoolean()).isFalse();

        // Organisation allows booking and payment: everything effective.
        expect(call("PUT", "/api/v1/hospitals/public-settings/organisation",
                "{\"discoveryEnabled\":true,\"onlineBookingAllowed\":true,\"onlinePaymentAllowed\":true}", admin), 200);
        effective = expect(call("GET", "/api/v1/internal/discovery/facilities/" + h + "/booking", null, service), 200);
        assertThat(effective.path("onlineBooking").asBoolean()).isTrue();
        assertThat(effective.path("onlinePayment").asBoolean()).isTrue();

        JsonNode list = expect(call("GET", "/api/v1/internal/discovery/facilities", null, service), 200);
        JsonNode mine = list.valueStream().filter(n -> n.path("hospitalId").asText().equals(h.toString())).findFirst().orElseThrow();
        assertThat(mine.path("city").asText()).isEqualTo("Hyderabad");
        assertThat(mine.path("latitude").asDouble()).isEqualTo(17.385);
        assertThat(mine.path("branchName").asText()).isEqualTo("Banjara Hills");
        // Contacts hidden (showContacts false); the hospital's private mobile/email are never part of the list.
        assertThat(mine.path("phone").isNull() || mine.path("phone").isMissingNode()).isTrue();
        assertThat(mine.toString()).doesNotContain("9999999999").doesNotContain("private@example.test");

        // An inactive hospital is never listed, even if its profile says listed.
        expect(call("PUT", "/api/v1/hospitals/" + inactive + "/public-profile", "{\"listed\":true}", admin), 200);
        assertThat(ids(expect(call("GET", "/api/v1/internal/discovery/facilities", null, service), 200))).doesNotContain(inactive.toString());

        // Turning listing off turns booking and payment off with it.
        JsonNode off = expect(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"listed\":false}", admin), 200);
        assertThat(off.path("onlineBookingEnabled").asBoolean()).isFalse();
        assertThat(off.path("onlinePaymentEnabled").asBoolean()).isFalse();
        assertThat(ids(expect(call("GET", "/api/v1/internal/discovery/facilities", null, service), 200))).doesNotContain(h.toString());

        // Stale version is refused.
        long version = off.path("version").asLong();
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"listed\":true,\"version\":" + (version - 1) + "}", admin)
                .statusCode()).isEqualTo(409);

        // Validation.
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"publicEmail\":\"not-an-email\"}", admin).statusCode()).isEqualTo(400);

        // Changes are audited.
        Integer audited = jdbc.queryForObject("select count(*) from hospital_audit_logs where hospital_id=? and action like '%PUBLIC%'", Integer.class, h);
        assertThat(audited).isGreaterThanOrEqualTo(4);
    }

    @Test
    void onlyAuthorisedStaffOfTheOrganisationCanChangeSettings() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID h = hospital(tenant, "Discovery Guard Hospital", "ACTIVE");
        // No profile authority.
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"listed\":true}",
                token(tenant, null, List.of("hospital.read"))).statusCode()).isEqualTo(403);
        // Another organisation.
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"listed\":true}",
                token(UUID.randomUUID(), null, List.of("hospital.read", "hospital.profile.manage"))).statusCode()).isIn(403, 404);
        // Another branch of the same organisation.
        assertThat(call("PUT", "/api/v1/hospitals/" + h + "/public-profile", "{\"listed\":true}",
                token(tenant, UUID.randomUUID(), List.of("hospital.read", "hospital.profile.manage"))).statusCode()).isEqualTo(403);
        // Organisation switches need organisation configuration authority.
        assertThat(call("PUT", "/api/v1/hospitals/public-settings/organisation", "{\"discoveryEnabled\":true}",
                token(tenant, null, List.of("hospital.read", "hospital.profile.manage"))).statusCode()).isEqualTo(403);
        // The internal list is not for user tokens.
        assertThat(call("GET", "/api/v1/internal/discovery/facilities", null,
                token(tenant, null, List.of("hospital.read", "hospital.profile.manage", "tenant.configuration.manage"))).statusCode()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select count(*) from hospital_public_profiles where hospital_id=?", Integer.class, h)).isZero();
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
                .claim("authorities", authorities);
        if (tenant != null) claims.claim("organizationId", tenant.toString());
        if (hospital != null) claims.claim("hospitalId", hospital.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

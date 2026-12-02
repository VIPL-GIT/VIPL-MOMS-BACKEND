package com.tattvamedha.moms.hospital.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.hospital.exception.ServiceUnavailableException;
import com.tattvamedha.moms.hospital.integration.reference.FacilityReferenceClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Facility hierarchy against a real PostgreSQL database: paged lists (1,000+ rows), search/status filters,
 * permanent deletion rules, cross-service reference checks, concurrency, scope and safe error bodies.
 * Requires HOSPITAL_IT_DB_URL (a database this test may migrate).
 */
@EnabledIfEnvironmentVariable(named = "HOSPITAL_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FacilityLifecycleIT {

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

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    private UUID tenantId;
    private UUID hospitalId;
    private String admin;

    @BeforeEach
    void seedHospital() throws Exception {
        tenantId = UUID.randomUUID();
        hospitalId = UUID.randomUUID();
        jdbc.update("""
                insert into hospitals(id,tenant_id,hospital_code,hospital_name,hospital_type,timezone,status,deleted,created_at,updated_at,version)
                values (?,?,?,?,'GENERAL','Asia/Kolkata','ACTIVE',false,now(),now(),0)""",
                hospitalId, tenantId, "IT-" + hospitalId.toString().substring(0, 8), "IT Hospital");
        admin = token(tenantId, hospitalId, List.of("hospital.read", "hospital.internal.manage", "hospital.profile.manage", "hospital.facility.campus.manage", "hospital.facility.campus.delete", "hospital.facility.building.manage", "hospital.facility.building.delete", "hospital.facility.floor.manage", "hospital.facility.floor.delete", "hospital.facility.wing.manage", "hospital.facility.wing.delete", "hospital.facility.room.manage", "hospital.facility.room.delete", "hospital.facility.bed.manage", "hospital.facility.bed.delete", "hospital.facility.location.manage", "hospital.facility.location.delete"));
    }

    @Test
    void pagedListsHandleThousandsOfRowsWithStableOrderSearchAndStatusFilters() throws Exception {
        UUID roomId = hierarchyUpToRoom();
        // 1,050 beds written straight to the table, 50 of them inactive.
        List<Object[]> rows = new ArrayList<>();
        for (int i = 1; i <= 1050; i++) {
            boolean inactive = i % 21 == 0;
            rows.add(new Object[] {UUID.randomUUID(), roomId, String.format("B-%04d", i), inactive ? "INACTIVE" : "AVAILABLE", !inactive});
        }
        jdbc.batchUpdate("""
                insert into hospital_beds(id,room_id,bed_number,status,active,created_at,updated_at,version)
                values (?,?,?,?,?,now(),now(),0)""", rows);

        String beds = "/api/v1/hospitals/" + hospitalId + "/facilities/rooms/" + roomId + "/beds";
        JsonNode first = get(beds, 200);
        assertThat(first.get("totalElements").asLong()).isEqualTo(1050);
        assertThat(first.get("size").asInt()).isEqualTo(20);
        assertThat(first.get("totalPages").asInt()).isEqualTo(53);
        assertThat(first.get("first").asBoolean()).isTrue();
        assertThat(first.get("hasNext").asBoolean()).isTrue();
        assertThat(first.get("hasPrevious").asBoolean()).isFalse();
        assertThat(first.get("content").get(0).get("bedNumber").asText()).isEqualTo("B-0001");

        JsonNode middle = get(beds + "?page=26&size=20", 200);
        assertThat(middle.get("content").get(0).get("bedNumber").asText()).isEqualTo("B-0521");
        assertThat(middle.get("hasPrevious").asBoolean()).isTrue();

        JsonNode last = get(beds + "?page=10&size=100", 200);
        // Picker lists ask for up to 200 rows; that must not be refused (it left the bed-mapping campus list empty).
        get(beds + "?size=200", 200);
        assertThat(last.get("last").asBoolean()).isTrue();
        assertThat(last.get("content").size()).isEqualTo(50);

        JsonNode beyond = get(beds + "?page=99", 200);
        assertThat(beyond.get("content").size()).isZero();

        JsonNode desc = get(beds + "?sort=bedNumber,desc&size=10", 200);
        assertThat(desc.get("content").get(0).get("bedNumber").asText()).isEqualTo("B-1050");

        JsonNode search = get(beds + "?search=b-10", 200);
        assertThat(search.get("totalElements").asLong()).isEqualTo(51); // B-1000..B-1050 ("b-10" does not match B-0100)
        JsonNode inactive = get(beds + "?status=INACTIVE&size=100", 200);
        assertThat(inactive.get("totalElements").asLong()).isEqualTo(50);
        JsonNode active = get(beds + "?status=ACTIVE", 200);
        assertThat(active.get("totalElements").asLong()).isEqualTo(1000);

        JsonNode tooBig = get(beds + "?size=201", 400);
        assertThat(tooBig.get("code").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(get(beds + "?page=-1", 400).get("message").asText()).contains("negative");
        assertThat(get(beds + "?sort=password,asc", 400).get("message").asText()).contains("not supported");
        assertThat(get(beds + "?status=DELETED", 400).get("code").asText()).isEqualTo("INVALID_REQUEST");

        // Another hospital's administrator cannot list these beds.
        String outsider = token(tenantId, UUID.randomUUID(), List.of("hospital.read", "hospital.internal.manage", "hospital.profile.manage", "hospital.facility.campus.manage", "hospital.facility.campus.delete", "hospital.facility.building.manage", "hospital.facility.building.delete", "hospital.facility.floor.manage", "hospital.facility.floor.delete", "hospital.facility.wing.manage", "hospital.facility.wing.delete", "hospital.facility.room.manage", "hospital.facility.room.delete", "hospital.facility.bed.manage", "hospital.facility.bed.delete", "hospital.facility.location.manage", "hospital.facility.location.delete"));
        assertThat(call("GET", beds, null, outsider).statusCode()).isEqualTo(403);
    }

    @Test
    void permanentDeletionFollowsTheSafetyRulesAndRemovesTheRow() throws Exception {
        UUID roomId = hierarchyUpToRoom();
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID bedId = id(post(base + "/rooms/" + roomId + "/beds", Map.of("bedNumber", "B-01", "bedType", "General"), 201));

        // Active records must be deactivated first.
        JsonNode active = delete(base + "/beds/" + bedId, admin, 409);
        assertThat(active.get("code").asText()).isEqualTo("DEACTIVATE_BEFORE_DELETE");
        assertThat(active.get("message").asText()).isEqualTo("Deactivate this bed before deleting it permanently.");

        patch(base + "/beds/" + bedId + "/status", Map.of("active", false, "reason", "Created by mistake"), 200);

        // Mapped in admission-service: blocked, row kept.
        when(references.admissionBedReferences(eq(tenantId), eq(hospitalId), eq(bedId))).thenReturn(1L);
        JsonNode history = delete(base + "/beds/" + bedId, admin, 409);
        assertThat(history.get("code").asText()).isEqualTo("BED_HAS_ADMISSION_HISTORY");
        assertThat(count("hospital_beds", bedId)).isEqualTo(1);

        // Admission service down: fail closed with 503, row kept.
        when(references.admissionBedReferences(eq(tenantId), eq(hospitalId), eq(bedId)))
                .thenThrow(new ServiceUnavailableException("Admission service could not confirm that this record is unused, so it was not deleted. Please try again shortly."));
        JsonNode down = delete(base + "/beds/" + bedId, admin, 503);
        assertThat(down.get("code").asText()).isEqualTo("DEPENDENCY_UNAVAILABLE");
        assertThat(count("hospital_beds", bedId)).isEqualTo(1);

        // A user without facility-management rights cannot delete.
        String reader = token(tenantId, hospitalId, List.of("hospital.read"));
        assertThat(call("DELETE", base + "/beds/" + bedId, null, reader).statusCode()).isEqualTo(403);

        // The room is blocked while it still has a bed.
        patch(base + "/rooms/" + roomId + "/status", Map.of("active", false, "reason", "Created by mistake"), 200);
        JsonNode roomBlocked = delete(base + "/rooms/" + roomId, admin, 409);
        assertThat(roomBlocked.get("code").asText()).isEqualTo("ROOM_HAS_BEDS");
        assertThat(roomBlocked.get("message").asText())
                .isEqualTo("This room cannot be deleted because it contains beds. Remove eligible unused beds first.");

        // Unused: the bed row is physically removed and the audit entry survives.
        org.mockito.Mockito.reset(references);
        when(references.admissionBedReferences(any(), any(), any())).thenReturn(0L);
        assertThat(call("DELETE", base + "/beds/" + bedId, null, admin).statusCode()).isEqualTo(204);
        assertThat(count("hospital_beds", bedId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from hospital_audit_logs where entity_id=? and action='BED_DELETED'",
                Long.class, bedId)).isEqualTo(1);

        // Deleting again: a clear 404, not a server error.
        assertThat(delete(base + "/beds/" + bedId, admin, 404).get("message").asText()).contains("may already have been deleted");

        // Now the empty room can go too.
        assertThat(call("DELETE", base + "/rooms/" + roomId, null, admin).statusCode()).isEqualTo(204);
        assertThat(count("hospital_rooms", roomId)).isZero();
    }

    @Test
    void serviceLocationDeletionChecksDepartmentMappingsAndChildrenNeedActiveParents() throws Exception {
        UUID roomId = hierarchyUpToRoom();
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID locationId = id(post(base + "/service-locations",
                Map.of("roomId", roomId.toString(), "code", "OPD1", "name", "OPD counter 1", "type", "OPD"), 201));
        patch(base + "/service-locations/" + locationId + "/status", Map.of("active", false, "reason", "Duplicate"), 200);

        when(references.departmentLocationReferences(any(), any(), eq(locationId))).thenReturn(2L);
        assertThat(delete(base + "/service-locations/" + locationId, admin, 409).get("code").asText())
                .isEqualTo("SERVICE_LOCATION_IN_USE");
        when(references.departmentLocationReferences(any(), any(), eq(locationId))).thenReturn(0L);
        assertThat(call("DELETE", base + "/service-locations/" + locationId, null, admin).statusCode()).isEqualTo(204);
        assertThat(count("hospital_service_locations", locationId)).isZero();

        // No new beds under an inactive room.
        patch(base + "/rooms/" + roomId + "/status", Map.of("active", false, "reason", "Closed"), 200);
        JsonNode blocked = post(base + "/rooms/" + roomId + "/beds", Map.of("bedNumber", "B-99"), 400);
        assertThat(blocked.get("message").asText()).contains("inactive");
    }

    @Test
    void concurrentDeletesOfTheSameBedSucceedOnceAndNeverFailWithServerErrors() throws Exception {
        UUID roomId = hierarchyUpToRoom();
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID bedId = id(post(base + "/rooms/" + roomId + "/beds", Map.of("bedNumber", "B-77"), 201));
        patch(base + "/beds/" + bedId + "/status", Map.of("active", false, "reason", "Mistake"), 200);
        when(references.admissionBedReferences(any(), any(), any())).thenReturn(0L);

        var pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Callable<Integer> task = () -> {
                start.await();
                return call("DELETE", base + "/beds/" + bedId, null, admin).statusCode();
            };
            results.add(pool.submit(task));
        }
        start.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : results) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertThat(codes).containsOnly(204, 404);
        assertThat(codes.stream().filter(c -> c == 204).count()).isEqualTo(1);
        assertThat(count("hospital_beds", bedId)).isZero();
    }

    @Test
    void errorBodiesAreFriendlyCarryAReferenceAndNeverLeakTechnicalDetail() throws Exception {
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        HttpResponse<String> invalid = call("POST", base + "/campuses", "{\"code\":\"\",\"name\":\"\",\"mainCampus\":false}", admin);
        assertThat(invalid.statusCode()).isEqualTo(400);
        JsonNode body = json.readTree(invalid.body());
        assertThat(body.get("code").asText()).isEqualTo("VALIDATION_FAILED");
        assertThat(body.get("errors").get(0).has("field")).isTrue();
        assertThat(body.get("correlationId").asText()).isNotBlank();

        HttpResponse<String> malformed = call("POST", base + "/campuses", "{not json", admin);
        assertThat(malformed.statusCode()).isEqualTo(400);

        post(base + "/campuses", Map.of("code", "MAIN", "name", "Main", "mainCampus", false), 201);
        HttpResponse<String> duplicate = call("POST", base + "/campuses", json.writeValueAsString(Map.of("code", "MAIN", "name", "Main again", "mainCampus", false)), admin);
        for (HttpResponse<String> r : List.of(invalid, malformed, duplicate)) {
            assertThat(r.body()).doesNotContain("Exception", "org.", "java.", "SQL", "constraint", "duplicate key");
        }
    }

    @Test
    void auditHistoryIsPagedNewestFirst() throws Exception {
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        for (int i = 0; i < 7; i++) {
            post(base + "/campuses", Map.of("code", "AC" + i + suffix(), "name", "Campus " + i, "mainCampus", false), 201);
        }
        String auditor = token(tenantId, hospitalId, List.of("hospital.read", "hospital.audit.read"));
        JsonNode page = expect(call("GET", "/api/v1/hospitals/" + hospitalId + "/audit-history?size=3", null, auditor), 200);
        assertThat(page.get("totalElements").asLong()).isEqualTo(7);
        assertThat(page.get("totalPages").asInt()).isEqualTo(3);
        assertThat(page.get("content").get(0).get("description").asText()).startsWith("AC6");
        JsonNode last = expect(call("GET", "/api/v1/hospitals/" + hospitalId + "/audit-history?size=3&page=2", null, auditor), 200);
        assertThat(last.get("content").size()).isEqualTo(1);
        assertThat(last.get("last").asBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ helpers

    /** Phase 18: rooms offered for a use come from the real hierarchy, with a readable location, and only this hospital's. */
    @Test
    void suitableRoomsAreListedWithTheirLocationAndOnlyForTheirHospital() throws Exception {
        UUID wardRoom = hierarchyUpToRoom();
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID floor = UUID.fromString(jdbc.queryForObject("select floor_id::text from hospital_rooms where id = ?", String.class, wardRoom));
        UUID opd = id(post(base + "/floors/" + floor + "/rooms", Map.of("roomNumber", "203", "roomName", "Cardiology OPD", "roomType", "CONSULTATION"), 201));
        UUID hall = id(post(base + "/floors/" + floor + "/rooms", Map.of("roomNumber", "204", "roomType", "OTHER", "maximumOccupancy", 2), 201));
        post(base + "/service-locations", Map.of("roomId", hall.toString(), "code", "OPDH" + suffix(), "name", "OPD hall", "type", "OPD"), 201);
        UUID xray = id(post(base + "/floors/" + floor + "/rooms", Map.of("roomNumber", "R1", "roomName", "X-ray 1", "roomType", "RADIOLOGY"), 201));
        // Phase 20: names pasted from a spreadsheet keep no tabs or edge spaces.
        UUID pasted = id(post(base + "/floors/" + floor + "/rooms", Map.of("roomNumber", "\t205 ", "roomName", "\tPasted room\t", "roomType", "OTHER"), 201));
        assertThat(jdbc.queryForObject("select room_number || '|' || room_name from hospital_rooms where id = ?", String.class, pasted))
                .isEqualTo("205|Pasted room");

        JsonNode consult = get(base + "/locations?usage=CONSULTATION", 200);
        java.util.List<String> ids = new java.util.ArrayList<>();
        consult.forEach(n -> ids.add(n.get("roomId").asText()));
        assertThat(ids).contains(opd.toString(), hall.toString()).doesNotContain(xray.toString(), wardRoom.toString());
        JsonNode first = null;
        for (JsonNode n : consult) {
            if (n.get("roomId").asText().equals(opd.toString())) {
                first = n;
            }
        }
        assertThat(first.get("label").asText()).endsWith("Block A › First › Room 203 · Cardiology OPD");
        JsonNode radiology = get(base + "/locations?usage=RADIOLOGY", 200);
        assertThat(radiology.size()).isEqualTo(1);
        assertThat(radiology.get(0).get("roomId").asText()).isEqualTo(xray.toString());

        // An inactive room is not offered; another hospital's administrator cannot list these rooms.
        patch(base + "/rooms/" + opd + "/status", Map.of("active", false, "reason", "Renovation"), 200);
        JsonNode after = get(base + "/locations?usage=CONSULTATION", 200);
        after.forEach(n -> assertThat(n.get("roomId").asText()).isNotEqualTo(opd.toString()));
        String outsider = token(tenantId, UUID.randomUUID(), List.of("hospital.read"));
        assertThat(call("GET", base + "/locations?usage=CONSULTATION", null, outsider).statusCode()).isEqualTo(403);
    }

    @Test
    void wingsAreExposedToAdmissionsForWardSetup() throws Exception {
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID campus = id(post(base + "/campuses", Map.of("code", "C" + suffix(), "name", "Main campus", "mainCampus", false), 201));
        UUID building = id(post(base + "/campuses/" + campus + "/buildings", Map.of("code", "B" + suffix(), "name", "Block A"), 201));
        UUID floor = id(post(base + "/buildings/" + building + "/floors", Map.of("code", "F1", "name", "First", "floorNumber", 1), 201));
        UUID wing = id(post(base + "/floors/" + floor + "/wings", Map.of("code", "WB", "name", "Wing B"), 201));
        UUID room = id(post(base + "/floors/" + floor + "/rooms", Map.of("wingId", wing.toString(), "roomNumber", "201", "roomType", "GENERAL_WARD"), 201));
        id(post(base + "/rooms/" + room + "/beds", Map.of("bedNumber", "B-1", "bedType", "General"), 201));

        String service = token(tenantId, hospitalId, List.of("internal.service"));
        JsonNode area = expect(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/areas/wings/" + wing, null, service), 200);
        assertThat(area.get("name").asText()).isEqualTo("Wing B");
        assertThat(area.get("floorName").asText()).isEqualTo("First");
        assertThat(area.get("buildingName").asText()).isEqualTo("Block A");
        assertThat(area.get("active").asBoolean()).isTrue();
        expect(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/areas/floors/" + floor, null, service), 200);
        expect(call("GET", "/api/v1/internal/hospitals/" + UUID.randomUUID() + "/areas/wings/" + wing, null, service), 404);
        JsonNode beds = expect(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/beds", null, service), 200);
        assertThat(beds.get(0).get("wingId").asText()).isEqualTo(wing.toString());
        // Staff tokens cannot read internal endpoints.
        assertThat(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/areas/wings/" + wing, null, admin).statusCode()).isEqualTo(403);

        // Phase 23: what clinical documents print in their header.
        JsonNode header = expect(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/document-header", null, service), 200);
        assertThat(header.get("hospitalName").asText()).isNotBlank();
        assertThat(header.has("timezone")).isTrue();
        expect(call("GET", "/api/v1/internal/hospitals/" + UUID.randomUUID() + "/document-header", null, service), 404);
        assertThat(call("GET", "/api/v1/internal/hospitals/" + hospitalId + "/document-header", null, admin).statusCode()).isEqualTo(403);
    }

    private UUID hierarchyUpToRoom() throws Exception {
        String base = "/api/v1/hospitals/" + hospitalId + "/facilities";
        UUID campus = id(post(base + "/campuses", Map.of("code", "C" + suffix(), "name", "Campus", "mainCampus", false), 201));
        UUID building = id(post(base + "/campuses/" + campus + "/buildings", Map.of("code", "B" + suffix(), "name", "Block A"), 201));
        UUID floor = id(post(base + "/buildings/" + building + "/floors", Map.of("code", "F1", "name", "First", "floorNumber", 1), 201));
        return id(post(base + "/floors/" + floor + "/rooms", Map.of("roomNumber", "101", "roomName", "Ward 1", "roomType", "GENERAL_WARD"), 201));
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private long count(String table, UUID id) {
        return jdbc.queryForObject("select count(*) from " + table + " where id = ?", Long.class, id);
    }

    private UUID id(JsonNode node) {
        return UUID.fromString(node.get("id").asText());
    }

    private JsonNode get(String path, int expected) throws Exception {
        return expect(call("GET", path, null, admin), expected);
    }

    private JsonNode post(String path, Object body, int expected) throws Exception {
        return expect(call("POST", path, json.writeValueAsString(body), admin), expected);
    }

    private JsonNode patch(String path, Object body, int expected) throws Exception {
        return expect(call("PATCH", path, json.writeValueAsString(body), admin), expected);
    }

    private JsonNode delete(String path, String bearer, int expected) throws Exception {
        return expect(call("DELETE", path, null, bearer), expected);
    }

    private JsonNode expect(HttpResponse<String> response, int expected) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? null : json.readTree(response.body());
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID tenant, UUID hospital, List<String> authorities) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience(List.of(audience))
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("hospitalId", hospital.toString())
                .claim("authorities", authorities)
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}

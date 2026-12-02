package com.tattvamedha.moms.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.admission.dto.AdmissionDtos.BedReference;
import com.tattvamedha.moms.admission.service.WardFacilityService.AreaReference;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** IPD wards set up from facility wings / floors (hospital-service stubbed) against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class WardFacilityIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();
    final UUID floor = UUID.randomUUID();
    final UUID wingB = UUID.randomUUID();
    final UUID wingC = UUID.randomUUID();
    final UUID roomB1 = UUID.randomUUID();
    final UUID roomC1 = UUID.randomUUID();
    final UUID roomNoWing = UUID.randomUUID();
    final List<BedReference> beds = new CopyOnWriteArrayList<>();

    @Autowired MockMvc mvc;
    @MockitoBean InternalServiceClient client;

    BedReference bed(String number, UUID room, String roomNumber, UUID wing, boolean active) {
        return new BedReference(UUID.randomUUID(), number, "STANDARD", "AVAILABLE", null, active, room, roomNumber, null, "GENERAL_WARD",
                null, floor, "First floor", hospital, "Main campus", "Block A", wing == null ? null : wing.equals(wingB) ? "Wing B" : "Wing C", wing);
    }

    @BeforeEach
    void stubs() {
        beds.clear();
        beds.add(bed("B1-1", roomB1, "101", wingB, true));
        beds.add(bed("B1-2", roomB1, "101", wingB, true));
        beds.add(bed("B1-3", roomB1, "101", wingB, false));
        beds.add(bed("C1-1", roomC1, "151", wingC, true));
        beds.add(bed("F-1", roomNoWing, "120", null, true));
        when(client.getOptional(eq("hospital-service"), anyString(), any(), any(), any())).thenAnswer(inv -> {
            String path = inv.getArgument(1);
            if (path.endsWith("/beds")) {
                return Optional.of(List.copyOf(beds));
            }
            if (path.contains("/areas/wings/")) {
                UUID id = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
                return id.equals(wingB) || id.equals(wingC)
                        ? Optional.of(new AreaReference("WING", id, id.equals(wingB) ? "B" : "C", id.equals(wingB) ? "Wing B" : "Wing C",
                                floor, "First floor", "Block A", "Main campus", true))
                        : Optional.empty();
            }
            if (path.contains("/areas/floors/")) {
                return Optional.of(new AreaReference("FLOOR", floor, "F1", "First floor", floor, "First floor", "Block A", "Main campus", true));
            }
            UUID bedId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
            return beds.stream().filter(b -> b.bedId().equals(bedId)).findFirst();
        });
    }

    JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "ward.admin"))
                .authorities(List.of(new SimpleGrantedAuthority("admission.read"), new SimpleGrantedAuthority("admission.ward.manage")));
    }

    JwtRequestPostProcessor reader() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "nurse"))
                .authorities(List.of(new SimpleGrantedAuthority("admission.read")));
    }

    String fromArea(String type, UUID area, String code, int expected) throws Exception {
        return mvc.perform(post("/api/v1/admissions/wards/from-facility").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"areaType":"%s","areaId":"%s",%s"wardType":"GENERAL","tariffClass":"GENERAL"}"""
                                .formatted(type, area, code == null ? "" : "\"code\":\"" + code + "\",")))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void wingBecomesWardWithItsBedsAndFacilityShowsIt() throws Exception {
        String created = fromArea("WING", wingB, null, 201);
        assertThat((String) JsonPath.read(created, "$.data.ward.code")).isEqualTo("W-B");
        assertThat((String) JsonPath.read(created, "$.data.ward.name")).isEqualTo("Wing B");
        assertThat((String) JsonPath.read(created, "$.data.ward.areaLabel")).isEqualTo("Main campus › Block A › First floor › Wing B");
        assertThat((Integer) JsonPath.read(created, "$.data.bedsAdded")).isEqualTo(2);
        assertThat((String) JsonPath.read(created, "$.data.skipped[0].reason")).contains("Inactive");
        String wardId = JsonPath.read(created, "$.data.ward.id");

        // Bed board offers only this wing's beds for the ward (admission: Ward → Room → Bed).
        mvc.perform(get("/api/v1/admissions/bed-board").param("wardId", wardId).with(reader()))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].roomNumber").value("101"));
        // The facility page reads which wing is which ward.
        mvc.perform(get("/api/v1/admissions/wards/facility-areas").with(reader()))
                .andExpect(jsonPath("$.data[0].areaId").value(wingB.toString()))
                .andExpect(jsonPath("$.data[0].beds").value(2));

        // Same wing again: refused. Readers cannot set up wards.
        fromArea("WING", wingB, "W-B2", 409);
        mvc.perform(post("/api/v1/admissions/wards/from-facility").with(reader()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"areaType\":\"WING\",\"areaId\":\"" + wingC + "\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\"}"))
                .andExpect(status().isForbidden());

        // A bed of another wing cannot be mapped into this ward by hand.
        UUID otherWingBed = beds.get(3).bedId();
        mvc.perform(post("/api/v1/admissions/ward-beds").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"wardId\":\"" + wardId + "\",\"bedId\":\"" + otherWingBed + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BED_OUTSIDE_WARD_AREA"));

        // New bed in the wing: sync adds it once.
        beds.add(bed("B2-1", UUID.randomUUID(), "102", wingB, true));
        mvc.perform(post("/api/v1/admissions/wards/" + wardId + "/sync-facility-beds").with(admin()))
                .andExpect(jsonPath("$.data.bedsAdded").value(1));
        mvc.perform(post("/api/v1/admissions/wards/" + wardId + "/sync-facility-beds").with(admin()))
                .andExpect(jsonPath("$.data.bedsAdded").value(0));
    }

    @Test
    void floorWardTakesOnlyRoomsOutsideWingsAndUnknownWingIsRefused() throws Exception {
        String created = fromArea("FLOOR", floor, "IPD-F1", 201);
        assertThat((Integer) JsonPath.read(created, "$.data.bedsAdded")).isEqualTo(1);
        assertThat((String) JsonPath.read(created, "$.data.ward.areaType")).isEqualTo("FLOOR");
        fromArea("WING", UUID.randomUUID(), "X1", 404);
        // A ward created the old way (no area) is not linked and cannot sync.
        String plain = mvc.perform(post("/api/v1/admissions/wards").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"PLAIN-1\",\"name\":\"Plain\",\"wardType\":\"GENERAL\",\"tariffClass\":\"GENERAL\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/v1/admissions/wards/" + JsonPath.read(plain, "$.data.id") + "/sync-facility-beds").with(admin()))
                .andExpect(jsonPath("$.code").value("WARD_NOT_LINKED"));
    }
}

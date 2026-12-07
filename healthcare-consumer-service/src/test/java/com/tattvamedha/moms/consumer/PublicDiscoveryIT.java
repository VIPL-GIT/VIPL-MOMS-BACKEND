package com.tattvamedha.moms.consumer;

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

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.consumer.discovery.DirectorySnapshot;
import com.tattvamedha.moms.consumer.discovery.DiscoverySources;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Public discovery: open GET endpoints over published data only (anonymous), filters/nearby/suggest, unlisted
 * hospitals invisible, private fields never in responses, images only for published owners; and booking at a new
 * organisation (offer found records, never auto-link; otherwise create and link with verified contacts).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PublicDiscoveryIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HYD = UUID.randomUUID();
    static final UUID VZG = UUID.randomUUID();
    static final UUID CARDIO = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID LOGO = UUID.randomUUID();
    static final UUID SCHEDULE = UUID.randomUUID();
    static final UUID CONSULT = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DirectorySnapshot snapshot;
    @MockitoBean DiscoverySources sources;
    @MockitoBean InternalServiceClient services;
    @MockitoBean HospitalDirectory hospitals;

    private static Map<String, Object> facility(UUID id, String name, String city, double lat, double lng, boolean booking) {
        Map<String, Object> f = new HashMap<>();
        f.put("hospitalId", id.toString());
        f.put("tenantId", TENANT.toString());
        f.put("name", name);
        f.put("type", "MULTISPECIALTY");
        f.put("branchName", city + " branch");
        f.put("locality", "Main Road");
        f.put("city", city);
        f.put("state", "Telangana");
        f.put("latitude", lat);
        f.put("longitude", lng);
        f.put("timezone", "Asia/Kolkata");
        f.put("hours", List.of());
        f.put("facilities", List.of("Pharmacy"));
        f.put("phone", "+91 40 1111 2222");
        f.put("logoFileId", id.equals(HYD) ? LOGO.toString() : null);
        f.put("onlineBooking", booking);
        f.put("onlinePayment", booking);
        f.put("paymentRequired", false);
        f.put("showFees", true);
        f.put("showAvailability", true);
        f.put("publishDepartments", true);
        f.put("publishDoctors", true);
        f.put("publishServices", true);
        f.put("emergencyServices", id.equals(HYD));
        return f;
    }

    @BeforeEach
    void stubs() {
        snapshot.invalidate();
        when(sources.facilities()).thenReturn(List.of(facility(HYD, "Sunrise Heart Hospital", "Hyderabad", 17.385, 78.4867, true),
                facility(VZG, "Seaside Clinic", "Visakhapatnam", 17.6868, 83.2185, false)));
        when(sources.departments(any())).thenReturn(List.of(Map.of("departmentId", CARDIO.toString(), "hospitalId", HYD.toString(),
                "name", "Cardiology", "type", "CLINICAL", "specialties", List.of("Interventional Cardiology"))));
        Map<String, Object> doctor = new HashMap<>();
        doctor.put("staffId", DOCTOR.toString());
        doctor.put("tenantId", TENANT.toString());
        doctor.put("name", "Dr Asha Rao");
        doctor.put("specialty", "Cardiology");
        doctor.put("qualifications", List.of("MBBS", "MD"));
        doctor.put("languages", List.of("English", "Telugu"));
        doctor.put("hospitals", List.of(Map.of("hospitalId", HYD.toString(), "hospitalName", "Sunrise Heart Hospital"),
                Map.of("hospitalId", UUID.randomUUID().toString(), "hospitalName", "Unpublished Hospital")));
        doctor.put("departments", List.of(Map.of("hospitalId", HYD.toString(), "departmentId", CARDIO.toString(), "departmentName", "Cardiology")));
        when(sources.doctors(any())).thenReturn(List.of(doctor));
        when(sources.services(any())).thenReturn(List.of(Map.of("serviceId", CONSULT.toString(), "hospitalId", HYD.toString(),
                "name", "Cardiology consultation", "type", "CONSULTATION", "category", "Consultations", "totalPrice", "590.00", "currency", "INR")));
        when(sources.sessions(any(), eq(HYD), eq(DOCTOR))).thenReturn(List.of(Map.of("scheduleId", SCHEDULE.toString(), "day", "MONDAY",
                "startTime", "09:00:00", "endTime", "12:00:00", "location", "OPD 2", "consultationServiceId", CONSULT.toString())));
        when(sources.fees(any())).thenReturn(List.of(Map.of("serviceId", CONSULT.toString(), "totalPrice", "590.00", "currency", "INR")));
        when(sources.availability(any(), eq(HYD), eq(DOCTOR), any())).thenReturn(List.of(Map.of("scheduleId", SCHEDULE.toString(),
                "location", "OPD 2", "slotMinutes", 30, "slots", List.of(
                        Map.of("startTime", "09:00:00", "endTime", "09:30:00", "bookable", true, "booked", 3, "capacity", 4),
                        Map.of("startTime", "09:30:00", "endTime", "10:00:00", "bookable", false, "unavailableReason", "Fully booked")))));
        when(sources.nextAvailable(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of(Map.of("doctorId", DOCTOR.toString(), "date", LocalDate.now().plusDays(1).toString(), "time", "09:00:00")));
        when(sources.image(eq(LOGO), eq("HOSPITAL_LOGO"), eq(HYD))).thenReturn(Optional.of(new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2}));
    }

    @Test
    void anonymousSearchAndPages() throws Exception {
        // No token at all.
        mvc.perform(get("/api/v1/public/discovery/search").param("q", "cardio"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hospitals.length()").value(1))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("Sunrise Heart Hospital"))
                .andExpect(jsonPath("$.data.hospitals[0].doctorCount").value(1))
                .andExpect(jsonPath("$.data.doctors[0].name").value("Dr Asha Rao"))
                .andExpect(jsonPath("$.data.doctors[0].hospitals.length()").value(1)) // unpublished hospital removed
                .andExpect(jsonPath("$.data.specialties[0].name").exists())
                .andExpect(jsonPath("$.data.services[0].price.amount").value("590.00"));
        // Nearby: from Visakhapatnam within 50 km only the Seaside clinic.
        mvc.perform(get("/api/v1/public/discovery/search").param("lat", "17.70").param("lng", "83.20").param("radiusKm", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hospitals.length()").value(1))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("Seaside Clinic"));
        // Filters.
        mvc.perform(get("/api/v1/public/discovery/search").param("onlineBooking", "true"))
                .andExpect(jsonPath("$.data.hospitals.length()").value(1)).andExpect(jsonPath("$.data.hospitals[0].name").value("Sunrise Heart Hospital"));
        mvc.perform(get("/api/v1/public/discovery/search").param("city", "visakhapatnam"))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("Seaside Clinic"));
        mvc.perform(get("/api/v1/public/discovery/suggest").param("q", "asha"))
                .andExpect(jsonPath("$.data[0].type").value("DOCTOR"));
        mvc.perform(get("/api/v1/public/discovery/locations")).andExpect(jsonPath("$.data.cities.length()").value(2));

        String page = mvc.perform(get("/api/v1/public/discovery/hospitals/" + HYD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departments[0].doctorCount").value(1))
                .andExpect(jsonPath("$.data.logoUrl").value("/api/v1/public/discovery/images/" + LOGO))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("tenantId");
        mvc.perform(get("/api/v1/public/discovery/hospitals/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/public/discovery/hospitals/" + HYD + "/doctors"))
                .andExpect(jsonPath("$.data.doctors[0].nextAvailableDate").exists());

        mvc.perform(get("/api/v1/public/discovery/doctors/" + DOCTOR)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.facilities[0].consultationFee.amount").value("590.00"))
                .andExpect(jsonPath("$.data.facilities[0].sessions[0].day").value("MONDAY"));
        String slots = mvc.perform(get("/api/v1/public/discovery/hospitals/" + HYD + "/doctors/" + DOCTOR + "/slots")
                        .param("date", LocalDate.now().plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sessions[0].slots[0].available").value(true))
                .andExpect(jsonPath("$.data.sessions[0].slots[1].available").value(false))
                .andExpect(jsonPath("$.data.sessions[0].fee.amount").value("590.00"))
                .andReturn().getResponse().getContentAsString();
        assertThat(slots).doesNotContain("\"booked\"").doesNotContain("capacity"); // how full a slot is stays private
        mvc.perform(get("/api/v1/public/discovery/hospitals/" + HYD + "/doctors/" + DOCTOR + "/slots")
                .param("date", LocalDate.now().minusDays(1).toString())).andExpect(status().is4xxClientError());
        // The doctor is not listed at the other hospital.
        mvc.perform(get("/api/v1/public/discovery/hospitals/" + VZG + "/doctors/" + DOCTOR + "/slots")
                .param("date", LocalDate.now().plusDays(1).toString())).andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/public/discovery/images/" + LOGO)).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get("/api/v1/public/discovery/images/" + UUID.randomUUID())).andExpect(status().isNotFound());

        // Only GET is public; other public-looking or private endpoints still need a token.
        mvc.perform(post("/api/v1/public/discovery/search")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/healthcare-consumers/me/patients")).andExpect(status().isUnauthorized());
    }

    @Test
    @SuppressWarnings("unchecked")
    void newOrganisationRegistration() throws Exception {
        UUID user = UUID.randomUUID();
        var app = jwt().jwt(j -> j.subject(user.toString()))
                .authorities(new SimpleGrantedAuthority("patient.self.read"), new SimpleGrantedAuthority("patient.self.link"));
        when(sources.booking(HYD)).thenReturn(Map.of("tenantId", TENANT.toString(), "listed", true, "onlineBooking", true,
                "onlinePayment", true, "paymentRequired", false));
        when(sources.booking(VZG)).thenReturn(Map.of("tenantId", TENANT.toString(), "listed", true, "onlineBooking", false));
        when(hospitals.tenantOf(HYD)).thenReturn(Optional.of(TENANT));
        String mobile = "90000" + String.format("%05d", (int) (System.nanoTime() % 100000));
        when(services.getOptional(eq("auth-service"), anyString(), any(), any(), any(ParameterizedTypeReference.class)))
                .thenReturn(Optional.of(Map.of("mobile", mobile, "email", "qa.newborn+" + user + "@example.test")));

        mvc.perform(get("/api/v1/healthcare-consumers/me/booking-context").param("hospitalId", HYD.toString()).with(app))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.patients.length()").value(0))
                .andExpect(jsonPath("$.data.canRegister").value(true));

        String body = "{\"hospitalId\":\"%s\",\"firstName\":\"Kiran\",\"lastName\":\"Online\",\"gender\":\"MALE\",\"dateOfBirth\":\"1992-02-03\"}";
        // Online booking off at this hospital: refused.
        mvc.perform(post("/api/v1/healthcare-consumers/me/organisations/register").with(app).contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(VZG))).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("ONLINE_BOOKING_OFF"));

        // A record with the account's verified mobile already exists: offered, not duplicated, not linked.
        UUID existing = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, date_of_birth, mobile, status, created_at, updated_at)
                VALUES (?, ?, ?, 'Kiran', 'Desk', 'MALE', DATE '1992-02-03', ?, 'ACTIVE', now(), now())""",
                existing, TENANT, "UHX" + System.nanoTime() % 1_000_000, mobile);
        mvc.perform(post("/api/v1/healthcare-consumers/me/organisations/register").with(app).contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(HYD))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RECORD_FOUND"));
        assertThat(jdbc.queryForObject("select count(*) from patient_app_links where user_account_id = ?", Integer.class, user)).isZero();
        mvc.perform(get("/api/v1/healthcare-consumers/me/booking-context").param("hospitalId", HYD.toString()).with(app))
                .andExpect(jsonPath("$.data.foundRecords.length()").value(1));
        jdbc.update("delete from patients where id = ?", existing); // test data only

        // No record: created with the verified contacts and linked to the account.
        mvc.perform(post("/api/v1/healthcare-consumers/me/organisations/register").with(app).contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(HYD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.relationship").value("SELF"))
                .andExpect(jsonPath("$.data.displayName").value("Kiran Online"));
        Map<String, Object> created = jdbc.queryForMap("""
                SELECT p.mobile, p.uhid, l.verification_method FROM patient_app_links l JOIN patients p ON p.id = l.patient_id
                WHERE l.user_account_id = ? AND l.status = 'ACTIVE'""", user);
        assertThat(created.get("mobile")).isEqualTo(mobile);
        assertThat(created.get("verification_method")).isEqualTo("ONLINE_REGISTRATION");
        // Registering yourself again is refused.
        mvc.perform(post("/api/v1/healthcare-consumers/me/organisations/register").with(app).contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(HYD))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_REGISTERED"));
        // Anonymous: refused.
        mvc.perform(post("/api/v1/healthcare-consumers/me/organisations/register").contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(HYD))).andExpect(status().isUnauthorized());
    }
}

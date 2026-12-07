package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Patient app access (4 Dec 2026): records found by the app account's verified mobile/email in every organisation,
 * confirmed with date of birth (birth year for an estimated age); front desk linking, removal and invitation; the
 * "record linked" notice and audit. Synthetic data only; other services are mocked.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientAppAccessIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final String ME = "/api/v1/healthcare-consumers/me";
    static final String BASE = "/api/v1/healthcare-consumers";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean InternalServiceClient services;
    @MockitoBean com.tattvamedha.moms.common.entitlement.EntitlementService entitlements;

    @org.junit.jupiter.api.BeforeEach
    void noSubscriptionUnlessStubbed() {
        org.mockito.Mockito.when(entitlements.get(any())).thenAnswer(inv -> com.tattvamedha.moms.common.entitlement.Entitlements.unknown(inv.getArgument(0)));
    }

    static JwtRequestPostProcessor app(UUID user) {
        return jwt().jwt(j -> j.subject(user.toString()))
                .authorities(new SimpleGrantedAuthority("patient.self.read"), new SimpleGrantedAuthority("patient.self.link"));
    }

    static JwtRequestPostProcessor staff(UUID tenant, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("hospitalId", hospital.toString()).claim("username", "front.desk").claim("roles", List.of("RECEPTIONIST")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor reception(UUID tenant, UUID hospital) {
        return staff(tenant, hospital, "healthcare.consumer.read", "healthcare.consumer.create", "healthcare.consumer.app-link.manage");
    }

    private static String mobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }

    private UUID patient(UUID tenant, String uhid, String mobile, String email, String dob, boolean estimated) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, date_of_birth, date_of_birth_estimated, mobile, email,
                    status, created_at, updated_at)
                VALUES (?, ?, ?, 'Lakshmi', 'Devi', 'FEMALE', CAST(? AS date), ?, ?, ?, 'ACTIVE', now(), now())""",
                id, tenant, uhid, dob, estimated, mobile, email);
        return id;
    }

    private void appAccountHas(UUID user, String mobile, String email) {
        doReturn(Optional.of(Map.of("userId", user.toString(), "mobile", mobile, "email", email, "displayName", "Lakshmi Devi")))
                .when(services).getOptional(eq("auth-service"), eq("/internal/patient-accounts/" + user + "/verified-contacts"),
                        any(), any(), any());
    }

    private void organisations(Map<String, String> names) {
        doReturn(Optional.of(Map.of("names", names)))
                .when(services).getOptional(eq("tenant-service"), startsWith("/api/v1/internal/tenants/names"), any(), any(), any());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sent(String key) {
        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        verify(services, atLeastOnce()).post(eq("notification-service"), any(), any(), any(), eq(key), body.capture(), any());
        return (Map<String, Object>) body.getValue();
    }

    @Test
    void recordsFoundByMyVerifiedContactsInEveryOrganisation() throws Exception {
        UUID sunrise = UUID.randomUUID();
        UUID lotus = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        String mobile = mobile();
        String email = "found." + System.nanoTime() + "@example.org";
        String uhid1 = "SR" + System.nanoTime() % 1_000_000;
        String uhid2 = "LT" + System.nanoTime() % 1_000_000;
        UUID atSunrise = patient(sunrise, uhid1, mobile, null, "1990-04-12", false);
        UUID atLotus = patient(lotus, uhid2, null, email.toUpperCase(), "1985-01-01", true); // age estimated at registration
        patient(sunrise, "OT" + System.nanoTime() % 1_000_000, mobile(), null, "1990-04-12", false); // someone else
        appAccountHas(user, mobile, email);
        organisations(Map.of(sunrise.toString(), "Sunrise Health", lotus.toString(), "Lotus Hospitals"));

        String found = mvc.perform(get(ME + "/found-records").with(app(user))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        // Masked: no full name, no full UHID.
        assertThat(found).doesNotContain("Lakshmi").doesNotContain(uhid1).doesNotContain(uhid2).contains("L*** D.");
        assertThat(JsonPath.<List<String>>read(found, "$.data[?(@.patientId=='" + atSunrise + "')].confirmWith")).containsExactly("DATE_OF_BIRTH");
        assertThat(JsonPath.<List<String>>read(found, "$.data[?(@.patientId=='" + atSunrise + "')].matchedBy")).containsExactly("MOBILE");
        assertThat(JsonPath.<List<String>>read(found, "$.data[?(@.patientId=='" + atLotus + "')].confirmWith")).containsExactly("BIRTH_YEAR");
        assertThat(JsonPath.<List<String>>read(found, "$.data[?(@.patientId=='" + atLotus + "')].organisationName")).containsExactly("Lotus Hospitals");

        // A wrong date of birth is refused (and counts against the hourly limit).
        mvc.perform(post(ME + "/found-records/" + atSunrise + "/confirm").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateOfBirth\":\"1991-04-12\"}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("LINK_NOT_VERIFIED"));

        // The estimated record: the birth year is enough. The code goes to the record's email.
        String challenge = mvc.perform(post(ME + "/found-records/" + atLotus + "/confirm").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"birthYear\":1985}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.sentTo[0]").value("F***@EXAMPLE.ORG"))
                .andReturn().getResponse().getContentAsString();
        String challengeId = JsonPath.read(challenge, "$.data.challengeId");
        Map<String, Object> request = sent("patient-link-" + challengeId);
        @SuppressWarnings("unchecked")
        List<Map<String, String>> to = (List<Map<String, String>>) request.get("recipients");
        assertThat(to).hasSize(1);
        assertThat(to.get(0).get("channel")).isEqualTo("EMAIL");
        String otp = String.valueOf(((Map<?, ?>) request.get("commonVariables")).get("otp"));

        mvc.perform(post(ME + "/link-requests/" + challengeId + "/verify").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + otp + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.organisationName").value("Lotus Hospitals"))
                .andExpect(jsonPath("$.data.linkedBy").value("PATIENT"));

        // Safety notice to the record's own contacts, and an audit entry.
        Map<String, Object> notice = sent(startsWithKey("patient-linked-"));
        assertThat(notice.get("type")).isEqualTo("PATIENT_APP_LINKED");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PATIENT_APP_LINKED%' and payload::text like ?",
                Integer.class, "%" + atLotus + "%")).isGreaterThan(0);

        // Linked records are no longer offered.
        mvc.perform(get(ME + "/found-records").with(app(user))).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].patientId").value(atSunrise.toString()));
        mvc.perform(get(ME + "/patients").with(app(user))).andExpect(jsonPath("$.data[0].organisationName").value("Lotus Hospitals"));

        // Confirming a record that does not use my contacts is refused.
        UUID stranger = patient(sunrise, "ST" + System.nanoTime() % 1_000_000, mobile(), null, "1990-04-12", false);
        mvc.perform(post(ME + "/found-records/" + stranger + "/confirm").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"dateOfBirth\":\"1990-04-12\"}")).andExpect(status().isNotFound());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sent(KeyPrefix prefix) {
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> bodies = ArgumentCaptor.forClass(Object.class);
        verify(services, atLeastOnce()).post(eq("notification-service"), any(), any(), any(), keys.capture(), bodies.capture(), any());
        for (int i = keys.getAllValues().size() - 1; i >= 0; i--) {
            if (keys.getAllValues().get(i).startsWith(prefix.value())) return (Map<String, Object>) bodies.getAllValues().get(i);
        }
        throw new AssertionError("Nothing sent with key " + prefix.value() + "*");
    }

    private record KeyPrefix(String value) {
    }

    private static KeyPrefix startsWithKey(String prefix) {
        return new KeyPrefix(prefix);
    }

    @Test
    void frontDeskLinksRemovesAndInvites() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID hospital = UUID.randomUUID();
        UUID appUser = UUID.randomUUID();
        String mobile = mobile();
        String body = mvc.perform(post(BASE + "/patients").with(staff(tenant, hospital, "healthcare.consumer.read", "healthcare.consumer.create"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"patient":{"firstName":"Ravi","lastName":"Reddy","gender":"MALE","dateOfBirth":"1984-02-10",
                                 "mobile":"%s","city":"Kurnool","state":"Andhra Pradesh"},"registrationType":"OPD"}""".formatted(mobile)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String patientId = JsonPath.read(body, "$.data.patient.id");
        String access = BASE + "/patients/" + patientId + "/app-access";

        // Nobody uses this mobile in the app yet: linking explains what to do; an invitation can be sent.
        mvc.perform(get(access).with(reception(tenant, hospital))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.links.length()").value(0))
                .andExpect(jsonPath("$.data.accountsUsingContacts.length()").value(0))
                .andExpect(jsonPath("$.data.inviteGoesTo[0]").value("******" + mobile.substring(6)));
        mvc.perform(post(access + "/links").with(reception(tenant, hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identityChecked\":true}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("NO_APP_ACCOUNT"));
        mvc.perform(post(access + "/invitation").with(reception(tenant, hospital))).andExpect(status().isOk());
        assertThat(sent(startsWithKey("patient-app-invite-" + patientId)).get("type")).isEqualTo("PATIENT_APP_INVITATION");

        // The patient signs up in the app with the same mobile.
        doReturn(Optional.of(Map.of("accounts", List.of(Map.of("userId", appUser.toString(), "displayName", "Ravi Reddy", "matchedBy", "MOBILE")))))
                .when(services).getOptional(eq("auth-service"), eq("/internal/patient-accounts?mobile=" + mobile), any(), any(), any());
        mvc.perform(get(access).with(reception(tenant, hospital)))
                .andExpect(jsonPath("$.data.accountsUsingContacts[0].accountName").value("R*** R."))
                .andExpect(jsonPath("$.data.accountsUsingContacts[0].matchedBy").value("MOBILE"));

        // Only holders of the new permission may link; identity must be checked in person.
        mvc.perform(post(access + "/links").with(staff(tenant, hospital, "healthcare.consumer.read")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"identityChecked\":true}")).andExpect(status().isForbidden());
        mvc.perform(post(access + "/links").with(reception(tenant, hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identityChecked\":false}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("IDENTITY_CHECK_REQUIRED"));
        String linked = mvc.perform(post(access + "/links").with(reception(tenant, hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identityChecked\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.links.length()").value(1))
                .andExpect(jsonPath("$.data.links[0].method").value("FRONT_DESK"))
                .andReturn().getResponse().getContentAsString();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_app_links WHERE patient_id = ? AND user_account_id = ? AND status = 'ACTIVE'",
                Integer.class, UUID.fromString(patientId), appUser)).isEqualTo(1);
        assertThat(sent(startsWithKey("patient-linked-")).get("type")).isEqualTo("PATIENT_APP_LINKED");

        // Another hospital of the organisation where the patient is not registered cannot see or change it.
        mvc.perform(get(access).with(reception(tenant, UUID.randomUUID()))).andExpect(status().isNotFound());

        // Removing a link needs a reason.
        String linkId = JsonPath.read(linked, "$.data.links[0].linkId");
        mvc.perform(post(access + "/links/" + linkId + "/remove").with(reception(tenant, hospital)).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        mvc.perform(post(access + "/links/" + linkId + "/remove").with(reception(tenant, hospital)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Mobile number now belongs to someone else\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.links.length()").value(0));
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%PATIENT_APP_UNLINKED%' and payload::text like ?",
                Integer.class, "%" + patientId + "%")).isGreaterThan(0);
    }

    private void entitled(UUID tenant, String... features) {
        org.mockito.Mockito.when(entitlements.get(tenant)).thenReturn(new com.tattvamedha.moms.common.entitlement.Entitlements(tenant, true, "ACTIVE",
                "RESTRICT_ADMIN", java.time.LocalDate.now().plusDays(100), null, java.util.Set.of(features), true));
    }

    private String linkWithCode(UUID user, String body, UUID patientId) throws Exception {
        String res = mvc.perform(post(ME + "/found-records/" + patientId + "/confirm").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String challengeId = JsonPath.read(res, "$.data.challengeId");
        String otp = String.valueOf(((Map<?, ?>) sent("patient-link-" + challengeId).get("commonVariables")).get("otp"));
        return mvc.perform(post(ME + "/link-requests/" + challengeId + "/verify").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + otp + "\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void familyMembersLinkAsGuardiansAndOneOwnAccountPerRecord() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID mother = UUID.randomUUID();
        UUID child = UUID.randomUUID();
        String mobile = mobile();
        // The child's record carries the mother's mobile (common for children).
        UUID childRecord = patient(tenant, "CH" + System.nanoTime() % 1_000_000, mobile, null, "2018-06-01", false);
        appAccountHas(mother, mobile, "mother." + System.nanoTime() + "@example.org");
        appAccountHas(child, mobile, "child." + System.nanoTime() + "@example.org");

        // The child's own account links first, as the patient.
        assertThat(JsonPath.<String>read(linkWithCode(child, "{\"dateOfBirth\":\"2018-06-01\"}", childRecord), "$.data.relationship")).isEqualTo("SELF");
        // The mother cannot also claim it as her own record ...
        mvc.perform(post(ME + "/found-records/" + childRecord + "/confirm").with(app(mother)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateOfBirth\":\"2018-06-01\"}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("LINK_SELF_TAKEN"));
        // ... but links it as a family member, again verified by a code to the record's contact.
        assertThat(JsonPath.<String>read(linkWithCode(mother, "{\"dateOfBirth\":\"2018-06-01\",\"relationship\":\"GUARDIAN\"}", childRecord),
                "$.data.relationship")).isEqualTo("GUARDIAN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM patient_app_links WHERE patient_id = ? AND status = 'ACTIVE'", Integer.class, childRecord)).isEqualTo(2);
        // An unknown relationship is refused.
        mvc.perform(post(ME + "/found-records/" + childRecord + "/confirm").with(app(mother)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"dateOfBirth\":\"2018-06-01\",\"relationship\":\"NEIGHBOUR\"}")).andExpect(status().is4xxClientError());
    }

    @Test
    void organisationsWithoutThePatientWebPortalAreHiddenOnTheWebOnly() throws Exception {
        UUID webOrg = UUID.randomUUID();
        UUID appOnlyOrg = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID webRecord = patient(webOrg, "WB" + System.nanoTime() % 1_000_000, mobile(), null, "1990-04-12", false);
        UUID appRecord = patient(appOnlyOrg, "AP" + System.nanoTime() % 1_000_000, mobile(), null, "1990-04-12", false);
        for (UUID p : List.of(webRecord, appRecord)) {
            jdbc.update("""
                    INSERT INTO patient_app_links (id, tenant_id, patient_id, user_account_id, relationship, status, verification_method, linked_at, created_at, updated_at)
                    SELECT ?, tenant_id, id, ?, 'SELF', 'ACTIVE', 'FRONT_DESK', now(), now(), now() FROM patients WHERE id = ?""", UUID.randomUUID(), user, p);
        }
        entitled(webOrg, "PATIENT_WEB_PORTAL", "PATIENT_MOBILE_APP");
        entitled(appOnlyOrg, "PATIENT_MOBILE_APP");

        // The Swastya app sees both; the patient web portal only the organisation that bought it.
        mvc.perform(get(ME + "/patients").with(app(user)).header("X-Client-Application", "Swastya"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get(ME + "/patients").with(app(user)).header("X-Client-Application", "Swastya Web"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].patientId").value(webRecord.toString()));
        // Other services ask with the channel: same answer.
        mvc.perform(get("/internal/app-accounts/" + user + "/patients?channel=WEB").with(jwt().jwt(j -> j.subject("records-service").claim("tokenType", "SERVICE"))
                        .authorities(new SimpleGrantedAuthority("internal.service"))))
                .andExpect(jsonPath("$.patients.length()").value(1));
    }
}

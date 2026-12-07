package com.tattvamedha.moms.treatment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyConflict;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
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
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import static org.mockito.Mockito.doThrow;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Phase 10: clinical history in treatment-service against real PostgreSQL — the patient timeline source, doctor
 * activity (with and without patient identity), diagnosis amendments on a finalized encounter, visit-link
 * validation and active medications.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ClinicalHistoryIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID OTHER_DOCTOR = UUID.randomUUID();
    static final UUID DEPT = UUID.randomUUID();
    static final UUID CBC = UUID.randomUUID();
    static final UUID PARACETAMOL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;

    @BeforeEach
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-2026-000901", "MRN-2026-000901", "Ravi Kumar", "MALE", LocalDate.of(1980, 5, 1), "O_POS", "9123456781", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                "Dr. Arjun", "DOCTOR", "ACTIVE", true, true, List.of(DEPT)));
        when(references.price(any(), eq(CBC), any(), any())).thenReturn(new PriceRef(CBC, "LAB-CBC", "Complete blood count",
                "LAB_TEST", null, "GENERAL", LocalDate.now(), new BigDecimal("350.00"), BigDecimal.ZERO, "999316", true, "BASE"));
        when(safety.medicine(any(), eq(PARACETAMOL))).thenReturn(new MedicineRef(PARACETAMOL, "MED-PCM", "Paracetamol 650",
                "Paracetamol", "650 mg", "TABLET", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(true, List.of()));
    }

    static JwtRequestPostProcessor user(UUID staffId, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString()).claim("username", "u"))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor doctor(UUID staffId) {
        return user(staffId, "treatment.read", "treatment.encounter.manage", "treatment.encounter.create", "treatment.diagnosis.enter",
                "treatment.encounter.amend", "treatment.encounter.complete", "treatment.order.create", "treatment.prescribe",
                "treatment.vitals.record");
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "healthcare-consumer-service"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
    }

    /** A completed consultation: diagnosis, lab order, prescription. Returns {encounterId, diagnosisId}. */
    String[] consultation(UUID patient) throws Exception {
        var r = mvc.perform(post("/api/v1/treatments/encounters").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"OPD\",\"appointmentId\":\"%s\",\"departmentId\":\"%s\",\"chiefComplaint\":\"Headache\"}"
                                .formatted(patient, UUID.randomUUID(), DEPT)))
                .andExpect(status().isCreated()).andReturn();
        String enc = JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
        var d = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icd10Code\":\"G44.2\",\"description\":\"Tension headache\",\"diagnosisType\":\"PROVISIONAL\",\"primaryDiagnosis\":true}"))
                .andExpect(status().isCreated()).andReturn();
        String diagnosis = JsonPath.read(d.getResponse().getContentAsString(), "$.data.id");
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/orders").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderType\":\"LAB\",\"serviceId\":\"%s\",\"priority\":\"ROUTINE\"}".formatted(CBC)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/prescriptions").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"650 mg\",\"route\":\"ORAL\",\"frequency\":\"1-0-1\",\"durationDays\":5,\"quantity\":10}]}"
                                .formatted(PARACETAMOL)))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/v1/treatments/encounters/" + enc + "/notes").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"followUpDate\":\"%s\",\"followUpInstructions\":\"Review in a week\"}".formatted(LocalDate.now().plusDays(7))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/complete").with(doctor(DOCTOR))).andExpect(status().isOk());
        return new String[] {enc, diagnosis};
    }

    String events(UUID patient, String extra) throws Exception {
        return mvc.perform(get("/api/v1/treatments/internal/history/events?patientId=" + patient + "&hospitalId=" + HOSPITAL + extra)
                        .with(service()).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void consultationIsInThePatientTimelineLinkedToItsEncounterAndPagesWithoutGapsOrRepeats() throws Exception {
        UUID patient = UUID.randomUUID();
        String enc = consultation(patient)[0];
        String page = events(patient, "&limit=50");
        List<String> types = JsonPath.read(page, "$.data.events[*].eventType");
        assertThat(types).contains("ENCOUNTER_STARTED", "ENCOUNTER_COMPLETED", "DIAGNOSIS_RECORDED", "INVESTIGATION_ORDERED",
                "PRESCRIPTION_ISSUED");
        List<String> encounters = JsonPath.read(page, "$.data.events[*].encounterId");
        assertThat(new HashSet<>(encounters)).containsExactly(enc);
        List<String> doctors = JsonPath.read(page, "$.data.events[?(@.eventType == 'PRESCRIPTION_ISSUED')].actorId");
        assertThat(doctors).containsExactly(DOCTOR.toString());
        List<String> summaries = JsonPath.read(page, "$.data.events[*].summary");
        assertThat(String.join(" ", summaries)).doesNotContain("Headache"); // no clinical note text in summaries
        int total = types.size();

        // Walk the timeline two events at a time: every event once, newest first.
        Set<String> seen = new HashSet<>();
        String cursor = null;
        String previous = null;
        do {
            String p = events(patient, "&limit=2" + (cursor == null ? "" : "&cursor=" + cursor));
            List<String> ids = JsonPath.read(p, "$.data.events[*].eventId");
            List<String> at = JsonPath.read(p, "$.data.events[*].occurredAt");
            for (int i = 0; i < ids.size(); i++) {
                assertThat(seen.add(ids.get(i))).as("event %s repeated", ids.get(i)).isTrue();
                if (previous != null) {
                    assertThat(Instant.parse(at.get(i))).isBeforeOrEqualTo(Instant.parse(previous));
                }
                previous = at.get(i);
            }
            cursor = com.jayway.jsonpath.JsonPath.using(com.jayway.jsonpath.Configuration.defaultConfiguration().addOptions(com.jayway.jsonpath.Option.DEFAULT_PATH_LEAF_TO_NULL)).parse(p).read("$.data.nextCursor"); // left out on the last page
        } while (cursor != null);
        assertThat(seen).hasSize(total);

        // Filters: category, and the patient-app audience (no diagnoses for the app).
        List<String> rx = JsonPath.read(events(patient, "&categories=PRESCRIPTION"), "$.data.events[*].category");
        assertThat(rx).isNotEmpty().allMatch("PRESCRIPTION"::equals);
        List<String> app = JsonPath.read(events(patient, "&patientAudience=true&limit=50"), "$.data.events[*].eventType");
        assertThat(app).contains("ENCOUNTER_COMPLETED", "PRESCRIPTION_ISSUED").doesNotContain("DIAGNOSIS_RECORDED");

        // Another hospital or another tenant sees nothing.
        String other = mvc.perform(get("/api/v1/treatments/internal/history/events?patientId=" + patient + "&hospitalId=" + UUID.randomUUID())
                        .with(service()).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(other, "$.data.events")).isEmpty();
        // Not reachable with a user token.
        mvc.perform(get("/api/v1/treatments/internal/history/events?patientId=" + patient + "&hospitalId=" + HOSPITAL).with(doctor(DOCTOR)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/treatments/internal/history/events?patientId=" + patient + "&hospitalId=" + HOSPITAL + "&cursor=bad!")
                        .with(service()).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
    }

    @Test
    void doctorActivityIsSelfOrPermittedAndHidesPatientsFromNonClinicalViewers() throws Exception {
        UUID patient = UUID.randomUUID();
        consultation(patient);
        String own = mvc.perform(get("/api/v1/treatments/doctors/" + DOCTOR + "/activity?size=50").with(doctor(DOCTOR)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> roles = JsonPath.read(own, "$.data.events[*].actorRole");
        assertThat(roles).contains("TREATING", "PRESCRIBER", "ORDERING");
        List<String> names = JsonPath.read(own, "$.data.events[*].patientName");
        assertThat(names).contains("Ravi Kumar");

        // Another doctor without doctor.activity.view: refused.
        mvc.perform(get("/api/v1/treatments/doctors/" + DOCTOR + "/activity").with(doctor(OTHER_DOCTOR)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        // An administrator with doctor.activity.view but no clinical access: activity without patient identity.
        String admin = mvc.perform(get("/api/v1/treatments/doctors/" + DOCTOR + "/activity?size=50")
                        .with(user(UUID.randomUUID(), "doctor.activity.view")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Object> events = JsonPath.read(admin, "$.data.events[*]");
        assertThat(events).isNotEmpty();
        // Empty fields are left out of responses (6 Dec 2026): hidden identity means no patientId at all.
        List<Object> hidden = JsonPath.read(admin, "$.data.events[*].patientId");
        assertThat(hidden).allMatch(java.util.Objects::isNull);
        List<Object> hiddenNames = JsonPath.read(admin, "$.data.events[*].patientName");
        assertThat(hiddenNames).allMatch(java.util.Objects::isNull);

        String summary = mvc.perform(get("/api/v1/treatments/doctors/" + DOCTOR + "/activity-summary").with(doctor(DOCTOR)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Map<String, Object> counts = JsonPath.read(summary, "$.data");
        assertThat(((Number) counts.get("completedEncounters")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) counts.get("prescriptions")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) counts.get("labOrders")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) counts.get("followUpsAdvised")).longValue()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void diagnosisAmendmentKeepsTheOriginalAndRecordsWhoWhyAndWhen() throws Exception {
        UUID patient = UUID.randomUUID();
        String[] c = consultation(patient);
        String enc = c[0];
        String original = c[1];
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses/" + original + "/amendments").with(doctor(OTHER_DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icd10Code\":\"G43.9\",\"description\":\"Migraine\",\"diagnosisType\":\"FINAL\",\"reason\":\"Review of history\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_TREATING_CLINICIAN"));
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses/" + original + "/amendments").with(doctor(DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Migraine\",\"diagnosisType\":\"FINAL\"}"))
                .andExpect(status().isBadRequest());
        String amended = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses/" + original + "/amendments").with(doctor(DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icd10Code\":\"G43.9\",\"description\":\"Migraine\",\"diagnosisType\":\"FINAL\",\"reason\":\"Review of history\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.supersedesId").value(original))
                .andExpect(jsonPath("$.data.amendedBy").value(DOCTOR.toString()))
                .andExpect(jsonPath("$.data.primaryDiagnosis").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(jdbc.queryForObject("select status || '|' || description from diagnoses where id = ?::uuid", String.class, original))
                .isEqualTo("SUPERSEDED|Tension headache");
        // The superseded version cannot be amended again; the correction can.
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses/" + original + "/amendments").with(doctor(DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Cluster headache\",\"diagnosisType\":\"FINAL\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/treatments/encounters/" + enc + "/revisions").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.fieldName == 'diagnosis')].previousText").value("Tension headache (G44.2)"))
                .andExpect(jsonPath("$.data[?(@.fieldName == 'diagnosis')].reason").value("Review of history"));
        List<String> types = JsonPath.read(events(patient, "&categories=DIAGNOSIS,AMENDMENT&limit=50"), "$.data.events[*].eventType");
        assertThat(types).contains("DIAGNOSIS_AMENDED", "NOTE_AMENDED");
        assertThat(JsonPath.<String>read(amended, "$.data.amendmentReason")).isEqualTo("Review of history");

        // An open encounter is corrected directly, not amended.
        var r = mvc.perform(post("/api/v1/treatments/encounters").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"OPD\",\"departmentId\":\"%s\"}".formatted(patient, DEPT)))
                .andExpect(status().isCreated()).andReturn();
        String open = JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
        var d = mvc.perform(post("/api/v1/treatments/encounters/" + open + "/diagnoses").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Fever\",\"diagnosisType\":\"PROVISIONAL\"}"))
                .andExpect(status().isCreated()).andReturn();
        mvc.perform(post("/api/v1/treatments/encounters/" + open + "/diagnoses/" + JsonPath.read(d.getResponse().getContentAsString(), "$.data.id")
                        + "/amendments").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Viral fever\",\"diagnosisType\":\"FINAL\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void encounterMustComeFromTheSamePatientsAppointmentAndActiveMedicationsAreListed() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID foreignAppointment = UUID.randomUUID();
        doThrow(new BusinessRuleException("APPOINTMENT_PATIENT_MISMATCH", "This appointment does not belong to the selected patient."))
                .when(references).appointmentForPatient(any(), eq(foreignAppointment), any());
        mvc.perform(post("/api/v1/treatments/encounters").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"OPD\",\"appointmentId\":\"%s\",\"departmentId\":\"%s\"}"
                                .formatted(patient, foreignAppointment, DEPT)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_PATIENT_MISMATCH"));
        assertThat(jdbc.queryForObject("select count(*) from encounters where patient_id = ?", Integer.class, patient)).isZero();

        consultation(patient);
        mvc.perform(get("/api/v1/treatments/patients/" + patient + "/active-medications").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].medicineName").value("Paracetamol 650"))
                .andExpect(jsonPath("$.data[0].prescriberName").value("Dr. Arjun"));
        mvc.perform(get("/api/v1/treatments/patients/" + patient + "/active-medications").with(user(DOCTOR, "doctor.activity.view")))
                .andExpect(status().isForbidden());
    }
}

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

/** Flow E (consultation, orders, prescriptions) and Flow K (theatre) against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ConsultationFlowIT {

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
    static final UUID APPENDECTOMY = UUID.randomUUID();
    static final UUID AMOXICILLIN = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;

    @BeforeEach
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-2026-000777", "MRN-2026-000010", "Sita Devi", "FEMALE", LocalDate.of(1970, 1, 1), "B_POS", "9123456780", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                "Dr. Meera", "DOCTOR", "ACTIVE", true, true, List.of(DEPT)));
        when(references.price(any(), eq(CBC), any(), any())).thenReturn(new PriceRef(CBC, "LAB-CBC", "Complete blood count",
                "LAB_TEST", null, "GENERAL", LocalDate.now(), new BigDecimal("350.00"), BigDecimal.ZERO, "999316", true, "BASE"));
        when(references.price(any(), eq(APPENDECTOMY), any(), any())).thenReturn(new PriceRef(APPENDECTOMY, "SUR-APP",
                "Laparoscopic appendectomy", "SURGERY", null, "GENERAL", LocalDate.now(), new BigDecimal("45000.00"),
                BigDecimal.ZERO, "999312", true, "BASE"));
        when(safety.medicine(any(), eq(AMOXICILLIN))).thenReturn(new MedicineRef(AMOXICILLIN, "MED-AMOX", "Amoxicillin 500",
                "Amoxicillin", "500 mg", "CAPSULE", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(true,
                List.of(new AllergyConflict(AMOXICILLIN, "Amoxicillin 500", "Penicillin", "SEVERE", "Anaphylaxis"))));
    }

    static JwtRequestPostProcessor doctor(UUID staffId) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString()).claim("username", "doctor"))
                .authorities(Arrays.stream(new String[]{"treatment.read", "treatment.encounter.manage", "treatment.encounter.create", "treatment.diagnosis.enter", "treatment.encounter.amend", "treatment.encounter.complete", "treatment.order.create",
                        "treatment.prescribe", "treatment.vitals.record", "treatment.surgery.manage"})
                        .map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    private String openEncounter() throws Exception {
        var r = mvc.perform(post("/api/v1/treatments/encounters").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"OPD\",\"appointmentId\":\"%s\",\"departmentId\":\"%s\",\"chiefComplaint\":\"Fever 3 days\"}"
                                .formatted(UUID.randomUUID(), UUID.randomUUID(), DEPT)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void consultationOrdersPrescriptionAndCompletion() throws Exception {
        String enc = openEncounter();
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "encounter-started:" + enc)).isEqualTo(1);
        // Phase 14: billing is told to attach the booking's consultation charge to this encounter.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where event_type = 'CHARGE_ENCOUNTER_LINKED' and payload->>'encounterId' = ?",
                Integer.class, enc)).isEqualTo(1);

        // Another doctor cannot document this encounter.
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses").with(doctor(OTHER_DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Viral fever\",\"diagnosisType\":\"PROVISIONAL\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_TREATING_CLINICIAN"));

        // Completing without a diagnosis is rejected.
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/complete").with(doctor(DOCTOR)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DIAGNOSIS_REQUIRED"));

        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/vitals").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"temperatureCelsius\":38.6,\"pulseRate\":104,\"systolicBp\":118,\"diastolicBp\":76,\"heightCm\":160,\"weightKg\":64}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.bmi").value(25.00));

        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/diagnoses").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icd10Code\":\"A90\",\"description\":\"Dengue fever\",\"diagnosisType\":\"PROVISIONAL\",\"primaryDiagnosis\":true}"))
                .andExpect(status().isCreated());

        var order = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/orders").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderType\":\"LAB\",\"serviceId\":\"%s\",\"priority\":\"URGENT\"}".formatted(CBC)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.serviceName").value("Complete blood count"))
                .andReturn();
        String orderId = JsonPath.read(order.getResponse().getContentAsString(), "$.data.id");
        assertThat(jdbc.queryForObject("select destination_service from outbox_events where idempotency_key = ?", String.class,
                "order:" + orderId)).isEqualTo("laboratory-service");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "charge:CLINICAL_ORDER:" + orderId)).isEqualTo(1);

        // Ordering a lab test as radiology is rejected.
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/orders").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderType\":\"RADIOLOGY\",\"serviceId\":\"%s\",\"priority\":\"ROUTINE\"}".formatted(CBC)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ORDER_SERVICE_MISMATCH"));

        // Allergy conflict blocks the prescription...
        String rx = "{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"500 mg\",\"route\":\"ORAL\",\"frequency\":\"1-0-1\",\"durationDays\":5,\"quantity\":10}]%s}";
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/prescriptions").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(rx.formatted(AMOXICILLIN, "")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ALLERGY_CONFLICT"));
        // ...unless the prescriber records an override reason (audited).
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/prescriptions").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(rx.formatted(AMOXICILLIN, ",\"allergyOverrideReason\":\"Allergy disproved by test dose\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.prescription.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.items[0].medicineName").value("Amoxicillin 500"));
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload->>'action' = 'ALLERGY_CONFLICT_OVERRIDDEN'",
                Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_PRESCRIPTION_READY'
                  and payload->'metadata'->>'deepLink' = 'moms://prescriptions'""", Integer.class)).isGreaterThanOrEqualTo(1);

        mvc.perform(put("/api/v1/treatments/encounters/" + enc + "/notes").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chiefComplaint\":\"Fever 3 days with myalgia\",\"examinationNotes\":\"No rash\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/complete").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Closed encounter rejects new entries; amendments keep history.
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/vitals").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pulseRate\":90}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENCOUNTER_CLOSED"));
        mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/amendments").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fieldName\":\"examinationNotes\",\"newText\":\"No rash. Mild hepatomegaly.\",\"reason\":\"Late entry\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/treatments/encounters/" + enc + "/revisions").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[1].amendment").value(true))
                .andExpect(jsonPath("$.data[1].previousText").value("No rash"));
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "encounter-completed:" + enc)).isEqualTo(1);
    }

    @Test
    void theatreCannotBeDoubleBookedAndSurgeryNeedsClearance() throws Exception {
        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        String body = "{\"patientId\":\"%s\",\"procedureServiceId\":\"%s\",\"surgeonId\":\"%s\",\"anaesthesiaType\":\"GENERAL\",\"theatreName\":\"OT-1\",\"scheduledStart\":\"%s\",\"scheduledEnd\":\"%s\"}";
        var first = mvc.perform(post("/api/v1/treatments/surgeries").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(UUID.randomUUID(), APPENDECTOMY, DOCTOR, start, start.plus(2, ChronoUnit.HOURS))))
                .andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(first.getResponse().getContentAsString(), "$.data.id");

        mvc.perform(post("/api/v1/treatments/surgeries").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(UUID.randomUUID(), APPENDECTOMY, OTHER_DOCTOR, start.plus(1, ChronoUnit.HOURS), start.plus(3, ChronoUnit.HOURS))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("THEATRE_UNAVAILABLE"));

        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/start").with(doctor(DOCTOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SURGERY_NOT_CLEARED"));
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/pre-op").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentVerified\":true,\"siteMarked\":true,\"preOpChecklistComplete\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PRE_OP_CLEARED"));
        // Withdrawing consent after clearance returns the booking to SCHEDULED and blocks the start again.
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/pre-op").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentVerified\":false,\"siteMarked\":true,\"preOpChecklistComplete\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SCHEDULED"));
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/start").with(doctor(DOCTOR)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SURGERY_NOT_CLEARED"));
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/pre-op").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consentVerified\":true,\"siteMarked\":true,\"preOpChecklistComplete\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PRE_OP_CLEARED"));
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/start").with(doctor(DOCTOR))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/treatments/surgeries/" + id + "/complete").with(doctor(DOCTOR)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"operativeNotes\":\"Uneventful laparoscopic appendectomy.\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.chargePosted").value(true));
    }
}

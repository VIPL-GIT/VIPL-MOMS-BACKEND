package com.tattvamedha.moms.treatment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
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

/**
 * After the consultation: a referral is answered by the receiving doctor, a medicine is stopped, and inpatient doses are
 * charted against the prescription. Synthetic data only; all names and medicines are test values.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class FollowThroughIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID CARDIOLOGIST = UUID.randomUUID();
    static final UUID NURSE = UUID.randomUUID();
    static final UUID MEDICINE = UUID.randomUUID();
    static final UUID GENERAL_MEDICINE = UUID.randomUUID();
    static final UUID CARDIOLOGY = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;
    /** Phase 25: admission-service care team (not running here). */
    @MockitoBean com.tattvamedha.moms.treatment.client.CareTeamClient careTeam;
    /** Phase 21: the nurse covers the patient's ward (admission-service is not running in this test). */
    @MockitoBean com.tattvamedha.moms.treatment.client.NursingAccessClient nursingAccess;

    @BeforeEach
    void stubs() {
        CareTeamStub.everyoneOnTheTeam(careTeam, jdbc);
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-000901", "MRN-TEST-000901", "Test Patient Ravi", "MALE", LocalDate.of(1965, 5, 5), "O_POS", "9000000001", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> new ClinicianRef(inv.getArgument(1), TENANT,
                inv.getArgument(1).equals(CARDIOLOGIST) ? "Dr. Test Cardiology" : "Dr. Test General", "DOCTOR", "ACTIVE", true, true,
                List.of(GENERAL_MEDICINE, CARDIOLOGY)));
        when(safety.medicine(any(), eq(MEDICINE))).thenReturn(new MedicineRef(MEDICINE, "MED-TEST-01", "Testamol 500",
                "Testamol", "500 mg", "TABLET", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(false, List.of()));
        when(nursingAccess.access(any(), any())).thenAnswer(inv -> {
            UUID admission = inv.getArgument(1);
            UUID patient = jdbc.queryForObject("select patient_id from encounters where admission_id = ? limit 1", UUID.class, admission);
            return new com.tattvamedha.moms.treatment.client.NursingAccessClient.AccessDecision(admission, patient, null, UUID.randomUUID(),
                    "Test Ward", "B-1", "ADMITTED", true, true);
        });
    }

    static JwtRequestPostProcessor user(UUID staffId, UUID departmentId, String name, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staffId.toString())
                        .claim("departmentId", departmentId.toString()).claim("username", name).claim("displayName", name))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor doctor(UUID staffId, UUID departmentId) {
        return user(staffId, departmentId, "Dr. Test", "treatment.read", "treatment.encounter.manage", "treatment.encounter.create",
                "treatment.diagnosis.enter", "treatment.encounter.complete", "treatment.prescribe", "treatment.vitals.record");
    }

    static JwtRequestPostProcessor nurse() {
        return user(NURSE, GENERAL_MEDICINE, "Nurse Test Asha", "treatment.read", "treatment.vitals.record", "treatment.medication.administer");
    }

    private String encounter(UUID doctor, UUID department, UUID patient, UUID admission) throws Exception {
        String extra = admission == null ? ",\"appointmentId\":\"%s\"".formatted(UUID.randomUUID())
                : ",\"admissionId\":\"%s\"".formatted(admission);
        String type = admission == null ? "OPD" : "IPD";
        var r = mvc.perform(post("/api/v1/treatments/encounters").with(doctor(doctor, department)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterType\":\"%s\",\"departmentId\":\"%s\",\"chiefComplaint\":\"Test complaint\"%s}"
                                .formatted(patient, type, department, extra)))
                .andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
        return id;
    }

    @Test
    void referralIsAnsweredByTheReceivingDoctorAndClosedWhenThePatientIsSeen() throws Exception {
        UUID patient = UUID.randomUUID();
        String enc = encounter(DOCTOR, GENERAL_MEDICINE, patient, null);
        var created = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/referrals").with(doctor(DOCTOR, GENERAL_MEDICINE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"encounterId\":\"%s\",\"referralType\":\"INTERNAL\",\"toDepartmentId\":\"%s\",\"toDoctorId\":\"%s\",\"reason\":\"Test: irregular pulse\",\"priority\":\"URGENT\"}"
                                .formatted(enc, CARDIOLOGY, CARDIOLOGIST)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.toDoctorName").value("Dr. Test Cardiology"))
                .andExpect(jsonPath("$.data.patientName").value("Test Patient Ravi"))
                .andReturn();
        String ref = JsonPath.read(created.getResponse().getContentAsString(), "$.data.id");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key = ?", Integer.class,
                "notification:referral:" + ref + ":STAFF_TASK_ASSIGNED") + jdbc.queryForObject(
                "select count(*) from outbox_events where idempotency_key like ?", Integer.class, "%referral:" + ref + "%"))
                .isGreaterThanOrEqualTo(1);

        // It is in the cardiologist's list, not in someone else's.
        mvc.perform(get("/api/v1/treatments/referrals?box=MINE").with(doctor(CARDIOLOGIST, CARDIOLOGY)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(ref));
        mvc.perform(get("/api/v1/treatments/referrals?box=MINE").with(doctor(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(0));
        mvc.perform(get("/api/v1/treatments/referrals?box=SENT").with(doctor(DOCTOR, GENERAL_MEDICINE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(ref));

        // Only the receiving doctor answers it; it cannot be completed before it is accepted.
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/accept").with(doctor(DOCTOR, GENERAL_MEDICINE)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_RECEIVING_CLINICIAN"));
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/complete").with(doctor(CARDIOLOGIST, CARDIOLOGY)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REFERRAL_STATUS"));
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/accept").with(doctor(CARDIOLOGIST, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Seeing today\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.responseNote").value("Seeing today"));
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/decline").with(doctor(CARDIOLOGIST, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Changed my mind\"}"))
                .andExpect(status().isConflict());

        // Completed with the cardiology consultation of the same patient; another patient's consultation is refused.
        String otherPatientsEncounter = encounter(CARDIOLOGIST, CARDIOLOGY, UUID.randomUUID(), null);
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/complete").with(doctor(CARDIOLOGIST, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seenEncounterId\":\"%s\"}".formatted(otherPatientsEncounter)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("REFERRAL_PATIENT_MISMATCH"));
        String seen = encounter(CARDIOLOGIST, CARDIOLOGY, patient, null);
        mvc.perform(post("/api/v1/treatments/referrals/" + ref + "/complete").with(doctor(CARDIOLOGIST, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seenEncounterId\":\"%s\"}".formatted(seen)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.seenEncounterId").value(seen));

        // A referral to a department (no doctor named) is answered by a doctor of that department, who then owns it.
        var toDept = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/referrals").with(doctor(DOCTOR, GENERAL_MEDICINE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"encounterId\":\"%s\",\"referralType\":\"INTERNAL\",\"toDepartmentId\":\"%s\",\"reason\":\"Test: echo review\",\"priority\":\"ROUTINE\"}".formatted(enc, CARDIOLOGY)))
                .andExpect(status().isCreated()).andReturn();
        String deptRef = JsonPath.read(toDept.getResponse().getContentAsString(), "$.data.id");
        UUID colleague = UUID.randomUUID();
        mvc.perform(get("/api/v1/treatments/referrals?box=MINE&status=OPEN").with(doctor(colleague, CARDIOLOGY)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(deptRef));
        mvc.perform(post("/api/v1/treatments/referrals/" + deptRef + "/decline").with(doctor(colleague, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Test: echo not needed, ECG normal\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DECLINED"));
    }

    @Test
    void inpatientDosesAreChartedAgainstThePrescriptionAndStoppedMedicinesAreBlocked() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID admission = UUID.randomUUID();
        String enc = encounter(DOCTOR, GENERAL_MEDICINE, patient, admission);
        var rx = mvc.perform(post("/api/v1/treatments/encounters/" + enc + "/prescriptions").with(doctor(DOCTOR, GENERAL_MEDICINE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST-TID\",\"durationDays\":3,\"quantity\":9}]}".formatted(MEDICINE)))
                .andExpect(status().isCreated()).andReturn();
        String body = rx.getResponse().getContentAsString();
        String prescriptionId = JsonPath.read(body, "$.data.prescription.id");
        String item = JsonPath.read(body, "$.data.items[0].id");

        mvc.perform(get("/api/v1/treatments/medication-chart?admissionId=" + admission).with(nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].medicineName").value("Testamol 500"))
                .andExpect(jsonPath("$.data.items[0].active").value(true));

        String chart = "/api/v1/treatments/prescription-items/" + item + "/administrations";
        // A doctor without the charting permission cannot chart; the nurse can.
        mvc.perform(post(chart).with(doctor(DOCTOR, GENERAL_MEDICINE)).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\"}"))
                .andExpect(status().isForbidden());
        var given = mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.doseGiven").value("1 tablet"))
                .andExpect(jsonPath("$.data.administeredByName").value("Nurse Test Asha"))
                .andReturn();
        String firstDose = JsonPath.read(given.getResponse().getContentAsString(), "$.data.id");

        // A second "given" ten minutes later is a possible double dose: refused unless confirmed.
        String soon = Instant.now().plus(10, ChronoUnit.MINUTES).minus(10, ChronoUnit.MINUTES).plusSeconds(60).toString();
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\",\"administeredAt\":\"%s\"}".formatted(soon)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("DOSE_RECENTLY_GIVEN"));
        // Held without a reason is refused; with a reason it is charted.
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"HELD\"}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"HELD\",\"reason\":\"Test: nil by mouth\"}"))
                .andExpect(status().isCreated());
        // Times in the future or more than a day back are refused.
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"MISSED\",\"reason\":\"x\",\"administeredAt\":\"%s\"}".formatted(Instant.now().plus(2, ChronoUnit.HOURS))))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("ADMINISTRATION_TIME_INVALID"));

        // A mistaken entry is kept but marked; then the dose can be charted again without the double-dose warning.
        mvc.perform(post("/api/v1/treatments/medication-administrations/" + firstDose + "/entered-in-error").with(nurse())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Test: charted on the wrong patient\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.enteredInErrorReason").value("Test: charted on the wrong patient"));
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\"}"))
                .andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select count(*) from medication_administrations where prescription_item_id = ?", Integer.class,
                UUID.fromString(item))).isEqualTo(3);

        // The doctor stops the medicine: the pharmacy is told, the chart shows it stopped and refuses new doses.
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescriptionId + "/items/" + item + "/discontinue").with(doctor(CARDIOLOGIST, CARDIOLOGY))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Test\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescriptionId + "/items/" + item + "/discontinue").with(doctor(DOCTOR, GENERAL_MEDICINE))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Test: symptoms resolved\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.discontinueReason").value("Test: symptoms resolved"));
        assertThat(jdbc.queryForObject("select destination_service from outbox_events where idempotency_key = ?", String.class,
                "rx-item-stop:" + item)).isEqualTo("pharmacy-service");
        mvc.perform(get("/api/v1/treatments/medication-chart?admissionId=" + admission).with(nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].active").value(false))
                .andExpect(jsonPath("$.data.items[0].administrations.length()").value(3));
        mvc.perform(post(chart).with(nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"GIVEN\",\"confirmRepeatDose\":true}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEDICINE_DISCONTINUED"));
        mvc.perform(post("/api/v1/treatments/prescriptions/" + prescriptionId + "/items/" + item + "/discontinue").with(doctor(DOCTOR, GENERAL_MEDICINE))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"again\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_DISCONTINUED"));
    }
}

package com.tattvamedha.moms.treatment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.treatment.client.CareTeamClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.AllergyCheckResult;
import com.tattvamedha.moms.treatment.client.ClinicalSafetyClient.MedicineRef;
import com.tattvamedha.moms.treatment.client.NursingAccessClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
 * Phase 25: one admission, many specialists (live scenarios A–J on the treatment side). The care team lives in
 * admission-service, which is not running here: it is simulated in memory with the same rules (members are added when a
 * consultation is accepted and removed when it ends). Synthetic data only.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class MultidisciplinaryCareIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID GENERAL = UUID.randomUUID();
    static final UUID CARDIOLOGY = UUID.randomUUID();
    static final UUID NEPHROLOGY = UUID.randomUUID();
    static final UUID ENDOCRINOLOGY = UUID.randomUUID();
    static final UUID ATTENDING = UUID.randomUUID();
    static final UUID CARDIO = UUID.randomUUID();
    static final UUID NEPHRO = UUID.randomUUID();
    static final UUID ENDO = UUID.randomUUID();
    static final UUID ENDO_2 = UUID.randomUUID();
    static final UUID STRANGER = UUID.randomUUID();
    static final UUID TROPONIN = UUID.randomUUID();
    static final UUID KFT = UUID.randomUUID();
    static final UUID HBA1C = UUID.randomUUID();
    static final UUID ECG = UUID.randomUUID();
    static final UUID CARDIO_VISIT = UUID.randomUUID();
    static final UUID MEDICINE = UUID.randomUUID();
    static final Map<UUID, List<UUID>> DEPARTMENTS = Map.of(ATTENDING, List.of(GENERAL), CARDIO, List.of(CARDIOLOGY),
            NEPHRO, List.of(NEPHROLOGY), ENDO, List.of(ENDOCRINOLOGY), ENDO_2, List.of(ENDOCRINOLOGY), STRANGER, List.of(GENERAL));
    static final Map<UUID, String> NAMES = Map.of(ATTENDING, "Dr. TEST Attending", CARDIO, "Dr. TEST Cardio", NEPHRO, "Dr. TEST Nephro",
            ENDO, "Dr. TEST Endo", ENDO_2, "Dr. TEST Endo Two", STRANGER, "Dr. TEST Stranger");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean ClinicalSafetyClient safety;
    @MockitoBean NursingAccessClient nursingAccess;
    @MockitoBean CareTeamClient careTeam;

    /** admission -> members (simulated admission-service care team). */
    final Map<UUID, Set<UUID>> team = new ConcurrentHashMap<>();
    final Map<UUID, UUID> patientOf = new ConcurrentHashMap<>();

    @BeforeEach
    void stubs() {
        when(references.activePatient(any(), any())).thenAnswer(inv -> new PatientRef(inv.getArgument(1), TENANT, HOSPITAL,
                "UHID-TEST-002501", "MRN-TEST-002501", "TEST Patient Multi", "MALE", LocalDate.of(1958, 3, 3), "B_POS", "9000000025", "ACTIVE"));
        when(references.clinician(any(), any(), any(), anyList())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            UUID dept = inv.getArgument(2);
            List<UUID> depts = DEPARTMENTS.getOrDefault(id, List.of(GENERAL));
            if (dept != null && !depts.contains(dept)) {
                throw new BusinessRuleException("CLINICIAN_NOT_IN_DEPARTMENT", "The doctor does not work in that department.");
            }
            return new ClinicianRef(id, TENANT, NAMES.getOrDefault(id, "Dr. TEST"), "DOCTOR", "ACTIVE", true, true, depts);
        });
        when(references.activeDepartment(any(), any())).thenAnswer(inv -> {
            UUID d = inv.getArgument(1);
            String name = d.equals(CARDIOLOGY) ? "TEST Cardiology" : d.equals(NEPHROLOGY) ? "TEST Nephrology"
                    : d.equals(ENDOCRINOLOGY) ? "TEST Endocrinology" : "TEST General Medicine";
            return new DepartmentRef(d, TENANT, HOSPITAL, "D", name, "ACTIVE");
        });
        price(TROPONIN, "LAB-TROP", "TEST Troponin I", "LAB_TEST", "900.00");
        price(KFT, "LAB-KFT", "TEST Kidney function test", "LAB_TEST", "650.00");
        price(HBA1C, "LAB-HBA1C", "TEST HbA1c", "LAB_TEST", "500.00");
        price(ECG, "PROC-ECG", "TEST 12-lead ECG", "PROCEDURE", "300.00");
        price(CARDIO_VISIT, "CONS-CARD-IPD", "TEST Cardiology inpatient visit", "CONSULTATION", "1200.00");
        when(safety.medicine(any(), eq(MEDICINE))).thenReturn(new MedicineRef(MEDICINE, "MED-TEST-25", "Testformin 500", "Testformin",
                "500 mg", "TABLET", "ACTIVE", false, false));
        when(safety.allergyCheck(any(), any(), anyList())).thenReturn(new AllergyCheckResult(false, List.of()));
        when(careTeam.access(any(), any(), any())).thenAnswer(inv -> {
            UUID admission = inv.getArgument(1);
            UUID staff = inv.getArgument(2);
            boolean member = staff != null && team.getOrDefault(admission, Set.of()).contains(staff);
            return new CareTeamClient.Access(admission, patientOf.get(admission), "IPD-TEST-25", "ADMITTED", true, ATTENDING,
                    NAMES.get(ATTENDING), GENERAL, UUID.randomUUID(), "TEST Medical Ward", "MW-07", member,
                    !member ? List.of() : staff.equals(ATTENDING) ? List.of("ATTENDING") : List.of("CONSULTANT"));
        });
        doAnswer(inv -> {
            team.computeIfAbsent(inv.getArgument(1), k -> ConcurrentHashMap.newKeySet()).add(inv.getArgument(3));
            return null;
        }).when(careTeam).addConsultant(any(), any(), any(), any(), any(), any(), any());
        doAnswer(inv -> {
            UUID admission = inv.getArgument(1);
            UUID referral = inv.getArgument(2);
            long followUp = inv.getArgument(3);
            if (followUp == 0) {
                UUID doctor = jdbc.queryForObject("select to_doctor_id from referrals where id = ?", UUID.class, referral);
                team.getOrDefault(admission, Set.of()).remove(doctor);
            }
            return null;
        }).when(careTeam).consultantDone(any(), any(), any(), anyLong(), anyString());
    }

    void price(UUID id, String code, String name, String type, String amount) {
        when(references.price(any(), eq(id), any(), any())).thenReturn(new PriceRef(id, code, name, type, null, "GENERAL", LocalDate.now(),
                new BigDecimal(amount), BigDecimal.ZERO, "999311", true, "CATALOGUE"));
    }

    static JwtRequestPostProcessor doctor(UUID staff, String... extra) {
        List<String> base = new java.util.ArrayList<>(List.of("treatment.read", "treatment.encounter.manage", "treatment.encounter.create",
                "treatment.diagnosis.enter", "treatment.encounter.complete", "treatment.prescribe", "treatment.order.create",
                "treatment.problem.manage", "treatment.result.acknowledge"));
        base.addAll(Arrays.asList(extra));
        UUID dept = DEPARTMENTS.getOrDefault(staff, List.of(GENERAL)).get(0);
        return jwt().jwt(j -> j.subject(UUID.nameUUIDFromBytes(staff.toString().getBytes()).toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", staff.toString()).claim("departmentId", dept.toString())
                        .claim("username", NAMES.getOrDefault(staff, "x")).claim("displayName", NAMES.getOrDefault(staff, "Dr. TEST")))
                .authorities(base.stream().map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE").claim("sourceService", "admission-service"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
    }

    String call(String method, String url, JwtRequestPostProcessor who, String body, int expected) throws Exception {
        var b = switch (method) {
            case "GET" -> get(url);
            case "PUT" -> put(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
            default -> post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "{}" : body);
        };
        b.header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()).header("Idempotency-Key", UUID.randomUUID().toString());
        return mvc.perform(b.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    static String code(String json) {
        return JsonPath.read(json, "$.code");
    }

    String ipdEncounter(UUID doctor, UUID admission, int expected) throws Exception {
        String r = call("POST", "/api/v1/treatments/encounters", doctor(doctor), """
                {"patientId":"%s","encounterType":"IPD","departmentId":"%s","admissionId":"%s","chiefComplaint":"TEST synthetic inpatient"}"""
                .formatted(patientOf.get(admission), DEPARTMENTS.get(doctor).get(0), admission), expected);
        return expected == 201 ? JsonPath.read(r, "$.data.id") : r;
    }

    String order(UUID doctor, String encounter, String type, UUID service, String extra, int expected) throws Exception {
        return call("POST", "/api/v1/treatments/encounters/" + encounter + "/orders", doctor(doctor),
                "{\"orderType\":\"%s\",\"serviceId\":\"%s\",\"priority\":\"URGENT\"%s}".formatted(type, service, extra), expected);
    }

    @Test
    void oneAdmissionManySpecialists() throws Exception {
        // A. Admission: the attending doctor is on the care team; another doctor of the hospital is not.
        UUID admission = UUID.randomUUID();
        patientOf.put(admission, UUID.randomUUID());
        team.put(admission, ConcurrentHashMap.newKeySet());
        team.get(admission).add(ATTENDING);
        String main = ipdEncounter(ATTENDING, admission, 201);
        assertThat(code(ipdEncounter(STRANGER, admission, 403))).isEqualTo("NOT_ON_CARE_TEAM");

        // B. Several conditions; one primary; no silent overwrite.
        String problems = "/api/v1/treatments/admissions/" + admission + "/problems";
        String pneumonia = JsonPath.read(call("POST", problems, doctor(ATTENDING), """
                {"code":"J18.9","description":"TEST Community-acquired pneumonia","classification":"PRIMARY","certainty":"CONFIRMED"}""", 201), "$.data.id");
        String diabetes = JsonPath.read(call("POST", problems, doctor(ATTENDING), """
                {"code":"E11.9","description":"TEST Type 2 diabetes, uncontrolled","responsibleDepartmentId":"%s"}""".formatted(ENDOCRINOLOGY), 201), "$.data.id");
        String ckd = JsonPath.read(call("POST", problems, doctor(ATTENDING), """
                {"code":"N18.3","description":"TEST Chronic kidney disease stage 3","responsibleDepartmentId":"%s"}""".formatted(NEPHROLOGY), 201), "$.data.id");
        String chestPain = JsonPath.read(call("POST", problems, doctor(ATTENDING), """
                {"code":"R07.9","description":"TEST Chest pain, cardiac cause to exclude","certainty":"PROVISIONAL","responsibleDepartmentId":"%s"}"""
                .formatted(CARDIOLOGY), 201), "$.data.id");
        assertThat(code(call("POST", problems, doctor(ATTENDING), "{\"description\":\"TEST Sepsis\",\"classification\":\"PRIMARY\"}", 409)))
                .isEqualTo("PRIMARY_PROBLEM_EXISTS");
        assertThat(code(call("POST", problems, doctor(STRANGER), "{\"description\":\"TEST x\"}", 403))).isEqualTo("NOT_ON_CARE_TEAM");
        String list = call("GET", problems, doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(list, "$.data[*].code")).containsExactly("J18.9", "E11.9", "N18.3", "R07.9");
        assertThat(JsonPath.<List<String>>read(list, "$.data[?(@.code == 'E11.9')].responsibleDepartmentName")).containsExactly("TEST Endocrinology");
        assertThat(code(call("GET", problems, doctor(STRANGER), null, 403))).isEqualTo("NOT_ON_CARE_TEAM");
        // A change based on an outdated view is refused.
        assertThat(code(call("POST", problems + "/" + diabetes + "/status", doctor(ATTENDING),
                "{\"status\":\"RESOLVED\",\"reason\":\"x\",\"version\":99}", 409))).isEqualTo("PROBLEM_CHANGED_MEANWHILE");

        // C. Three specialist requests: a named cardiologist, the nephrology department, a named endocrinologist.
        String consult = "/api/v1/treatments/admissions/" + admission + "/consultations";
        String cardioReq = JsonPath.read(call("POST", consult, doctor(ATTENDING), """
                {"toDepartmentId":"%s","toDoctorId":"%s","reason":"TEST: chest pain with raised troponin?","clinicalContext":"TEST: diabetic, CKD 3",
                 "relatedProblemId":"%s","priority":"URGENT"}""".formatted(CARDIOLOGY, CARDIO, chestPain), 201), "$.data.id");
        String nephroReq = JsonPath.read(call("POST", consult, doctor(ATTENDING), """
                {"toDepartmentId":"%s","reason":"TEST: creatinine rising","relatedProblemId":"%s","priority":"ROUTINE"}""".formatted(NEPHROLOGY, ckd), 201), "$.data.id");
        String endoReq = JsonPath.read(call("POST", consult, doctor(ATTENDING), """
                {"toDepartmentId":"%s","toDoctorId":"%s","reason":"TEST: insulin plan","relatedProblemId":"%s"}""".formatted(ENDOCRINOLOGY, ENDO, diabetes), 201), "$.data.id");
        // Only doctors of the receiving department; never a fallback to someone else.
        assertThat(code(call("POST", consult, doctor(ATTENDING), "{\"toDepartmentId\":\"%s\",\"toDoctorId\":\"%s\",\"reason\":\"x\"}"
                .formatted(CARDIOLOGY, NEPHRO), 422))).isEqualTo("CLINICIAN_NOT_IN_DEPARTMENT");
        assertThat(code(call("POST", consult, doctor(STRANGER), "{\"toDepartmentId\":\"%s\",\"reason\":\"x\"}".formatted(CARDIOLOGY), 403)))
                .isEqualTo("NOT_ON_CARE_TEAM");
        // Worklists: the cardiologist sees theirs; a nephrologist sees the department request; nobody else answers it.
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/treatments/consultations?box=MINE", doctor(CARDIO), null, 200), "$.data[*].id"))
                .containsExactly(cardioReq);
        String nephroList = call("GET", "/api/v1/treatments/consultations?box=MINE", doctor(NEPHRO), null, 200);
        assertThat(JsonPath.<List<String>>read(nephroList, "$.data[*].id")).containsExactly(nephroReq);
        assertThat((String) JsonPath.read(nephroList, "$.data[0].bedNumber")).isEqualTo("MW-07");
        assertThat((String) JsonPath.read(nephroList, "$.data[0].wardName")).isEqualTo("TEST Medical Ward");
        assertThat(code(call("POST", "/api/v1/treatments/consultations/" + nephroReq + "/accept", doctor(CARDIO), null, 403)))
                .isEqualTo("NOT_RECEIVING_CLINICIAN");

        // D. Consultations: accept (joins the care team), start (own inpatient encounter, no OPD appointment).
        call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/accept", doctor(CARDIO), "{\"note\":\"TEST: seeing within the hour\"}", 200);
        assertThat(team.get(admission)).contains(CARDIO);
        String started = call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/start", doctor(CARDIO), null, 200);
        String cardioEnc = JsonPath.read(started, "$.data.consultationEncounterId");
        assertThat(call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/start", doctor(CARDIO), null, 200)).contains(cardioEnc); // idempotent
        assertThat(jdbc.queryForObject("select encounter_type || ':' || doctor_id || ':' || coalesce(appointment_id::text, 'none') from encounters where id = ?",
                String.class, UUID.fromString(cardioEnc))).isEqualTo("IPD:" + CARDIO + ":none");
        call("POST", "/api/v1/treatments/consultations/" + nephroReq + "/accept", doctor(NEPHRO), null, 200);
        String nephroEnc = JsonPath.read(call("POST", "/api/v1/treatments/consultations/" + nephroReq + "/start", doctor(NEPHRO), null, 200),
                "$.data.consultationEncounterId");

        // E/F. Orders by several doctors on the same admission, each with its doctor and problem.
        String ecg = JsonPath.read(order(CARDIO, cardioEnc, "PROCEDURE", ECG, ",\"problemId\":\"%s\"".formatted(chestPain), 201), "$.data.id");
        String trop = JsonPath.read(order(CARDIO, cardioEnc, "LAB", TROPONIN, ",\"problemId\":\"%s\"".formatted(chestPain), 201), "$.data.id");
        String kft = JsonPath.read(order(NEPHRO, nephroEnc, "LAB", KFT, ",\"problemId\":\"%s\"".formatted(ckd), 201), "$.data.id");
        // The attending doctor orders the same troponin: warned, not blocked; confirmed with a reason it is kept.
        String dup = order(ATTENDING, main, "LAB", TROPONIN, "", 409);
        assertThat(code(dup)).isEqualTo("POSSIBLE_DUPLICATE_ORDER");
        assertThat((String) JsonPath.read(dup, "$.message")).contains("Dr. TEST Cardio");
        assertThat(code(order(ATTENDING, main, "LAB", TROPONIN, ",\"confirmDuplicate\":true", 409))).isEqualTo("POSSIBLE_DUPLICATE_ORDER");
        String repeat = order(ATTENDING, main, "LAB", TROPONIN, ",\"confirmDuplicate\":true,\"duplicateReason\":\"TEST: repeat at 6 hours\"", 201);
        assertThat((String) JsonPath.read(repeat, "$.data.duplicateReason")).isEqualTo("TEST: repeat at 6 hours");
        // A problem from another admission cannot be linked.
        UUID otherAdmission = UUID.randomUUID();
        patientOf.put(otherAdmission, UUID.randomUUID());
        team.put(otherAdmission, ConcurrentHashMap.newKeySet());
        team.get(otherAdmission).add(ATTENDING);
        String otherEnc = ipdEncounter(ATTENDING, otherAdmission, 201);
        assertThat(code(order(ATTENDING, otherEnc, "LAB", HBA1C, ",\"problemId\":\"%s\"".formatted(diabetes), 422))).isEqualTo("PROBLEM_NOT_ON_ADMISSION");

        // Results: laboratory releases the troponin; the ordering doctor and the attending doctor must acknowledge it.
        call("POST", "/api/v1/treatments/internal/order-status", service(), "{\"clinicalOrderId\":\"%s\",\"status\":\"COMPLETED\",\"resultSummary\":\"TEST Troponin I 0.01 ng/mL\"}"
                .formatted(trop), 200);
        String inv = "/api/v1/treatments/admissions/" + admission + "/investigations";
        String all = call("GET", inv, doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(all, "$.data[*].orderedByName")).contains("Dr. TEST Cardio", "Dr. TEST Nephro", "Dr. TEST Attending");
        assertThat(JsonPath.<List<String>>read(all, "$.data[?(@.orderId == '" + kft + "')].problem")).containsExactly("TEST Chronic kidney disease stage 3");
        assertThat(JsonPath.<List<String>>read(call("GET", inv + "?awaitingMine=true", doctor(CARDIO), null, 200), "$.data[*].orderId")).containsExactly(trop);
        assertThat(JsonPath.<List<String>>read(call("GET", inv + "?awaitingMine=true", doctor(NEPHRO), null, 200), "$.data[*].orderId")).isEmpty();
        assertThat(code(call("POST", "/api/v1/treatments/orders/" + kft + "/acknowledge", doctor(NEPHRO), null, 409))).isEqualTo("RESULT_NOT_AVAILABLE");
        call("POST", "/api/v1/treatments/orders/" + trop + "/acknowledge", doctor(CARDIO), "{\"note\":\"TEST: negative, repeat in 6 h\"}", 200);
        assertThat(code(call("POST", "/api/v1/treatments/orders/" + trop + "/acknowledge", doctor(CARDIO), null, 409))).isEqualTo("RESULT_ALREADY_ACKNOWLEDGED");
        assertThat(JsonPath.<List<String>>read(call("GET", inv + "?awaitingMine=true", doctor(CARDIO), null, 200), "$.data[*].orderId")).isEmpty();
        assertThat(JsonPath.<List<String>>read(call("GET", inv + "?awaitingMine=true", doctor(ATTENDING), null, 200), "$.data[*].orderId")).containsExactly(trop);
        assertThat(code(call("POST", "/api/v1/treatments/orders/" + trop + "/acknowledge", doctor(STRANGER), null, 403))).isEqualTo("NOT_ON_CARE_TEAM");

        // G. Shared medication list: the same medicine from a second prescriber is flagged; confirmed, both are shown.
        String rx = "{\"items\":[{\"medicineId\":\"%s\",\"dose\":\"1 tablet\",\"route\":\"ORAL\",\"frequency\":\"TEST twice daily\",\"durationDays\":5,\"quantity\":10}]%s}";
        call("POST", "/api/v1/treatments/encounters/" + main + "/prescriptions", doctor(ATTENDING), rx.formatted(MEDICINE, ",\"problemId\":\"" + diabetes + "\""), 201);
        call("POST", "/api/v1/treatments/consultations/" + endoReq + "/accept", doctor(ENDO), null, 200);
        String endoEnc = JsonPath.read(call("POST", "/api/v1/treatments/consultations/" + endoReq + "/start", doctor(ENDO), null, 200),
                "$.data.consultationEncounterId");
        assertThat(code(call("POST", "/api/v1/treatments/encounters/" + endoEnc + "/prescriptions", doctor(ENDO), rx.formatted(MEDICINE, ""), 409)))
                .isEqualTo("POSSIBLE_DUPLICATE_MEDICINE");
        call("POST", "/api/v1/treatments/encounters/" + endoEnc + "/prescriptions", doctor(ENDO), rx.formatted(MEDICINE, ",\"confirmDuplicate\":true"), 201);
        String meds = call("GET", "/api/v1/treatments/admissions/" + admission + "/medication-status", doctor(ATTENDING), null, 200);
        assertThat(JsonPath.<List<String>>read(meds, "$.data.lines[*].prescriberName")).containsExactlyInAnyOrder("Dr. TEST Attending", "Dr. TEST Endo");
        assertThat(JsonPath.<List<Boolean>>read(meds, "$.data.lines[*].alsoActiveFromAnotherPrescriber")).containsOnly(true);
        assertThat(JsonPath.<List<String>>read(meds, "$.data.lines[*].prescriberDepartment")).contains("TEST Endocrinology");

        // Hospital policy: consultants only recommend. The nephrologist (consultant only) cannot order; the attending can.
        JwtRequestPostProcessor superintendent = doctor(UUID.randomUUID(), "treatment.encounter.override", "admission.careteam.manage");
        call("PUT", "/api/v1/treatments/consultation-policy", superintendent,
                "{\"consultantOrderMode\":\"RECOMMEND\",\"followUpAccessHours\":48,\"duplicateWindowHours\":24,\"urgentResponseMinutes\":60}", 200);
        assertThat(code(order(NEPHRO, nephroEnc, "LAB", HBA1C, "", 403))).isEqualTo("CONSULTANT_MAY_ONLY_RECOMMEND");
        order(ATTENDING, main, "LAB", HBA1C, ",\"problemId\":\"%s\"".formatted(diabetes), 201);
        call("PUT", "/api/v1/treatments/consultation-policy", superintendent,
                "{\"consultantOrderMode\":\"DIRECT\",\"followUpAccessHours\":48,\"duplicateWindowHours\":24}", 200);

        // H. Care-team security: when the nephrologist's access ends, writing on their own encounter stops at once.
        team.get(admission).remove(NEPHRO);
        assertThat(code(order(NEPHRO, nephroEnc, "LAB", KFT, ",\"confirmDuplicate\":true,\"duplicateReason\":\"x\"", 403))).isEqualTo("NOT_ON_CARE_TEAM");
        team.get(admission).add(NEPHRO);

        // Reassignment keeps history: the endocrinology request moves to a colleague (before acceptance by the new doctor).
        String endo2 = JsonPath.read(call("POST", consult, doctor(ATTENDING), """
                {"toDepartmentId":"%s","toDoctorId":"%s","reason":"TEST: thyroid review"}""".formatted(ENDOCRINOLOGY, ENDO), 201), "$.data.id");
        String reassigned = call("POST", "/api/v1/treatments/consultations/" + endo2 + "/assign", doctor(ATTENDING),
                "{\"doctorId\":\"%s\",\"note\":\"TEST: Dr Endo on leave\"}".formatted(ENDO_2), 200);
        assertThat((String) JsonPath.read(reassigned, "$.data.toDoctorName")).isEqualTo("Dr. TEST Endo Two");
        assertThat(JsonPath.<List<String>>read(reassigned, "$.data.events[*].event")).containsExactly("REQUESTED", "REASSIGNED");
        assertThat((String) JsonPath.read(reassigned, "$.data.events[1].fromDoctorName")).isEqualTo("Dr. TEST Endo");
        assertThat(code(call("POST", "/api/v1/treatments/consultations/" + endo2 + "/accept", doctor(ENDO), null, 403))).isEqualTo("NOT_RECEIVING_CLINICIAN");

        // I. Completing the cardiology consultation: structured note, one consultation charge on the admission.
        assertThat(code(call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/complete", doctor(CARDIO), "{\"findings\":\"x\"}", 422)))
                .isEqualTo("CONSULTATION_NOTE_REQUIRED");
        assertThat(code(call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/complete", doctor(NEPHRO),
                "{\"findings\":\"x\",\"recommendations\":\"y\"}", 403))).isEqualTo("NOT_ASSIGNED_SPECIALIST");
        String done = call("POST", "/api/v1/treatments/consultations/" + cardioReq + "/complete", doctor(CARDIO), """
                {"findings":"TEST: ECG sinus rhythm, troponin negative","assessment":"TEST: non-cardiac chest pain",
                 "recommendations":"TEST: no cardiac medicines needed; repeat troponin at 6 h","followUpInstructions":"TEST: call if pain recurs",
                 "consultationServiceId":"%s"}""".formatted(CARDIO_VISIT), 200);
        assertThat((String) JsonPath.read(done, "$.data.status")).isEqualTo("COMPLETED");
        assertThat(JsonPath.<List<String>>read(done, "$.data.events[*].event")).containsExactly("REQUESTED", "ACCEPTED", "STARTED", "COMPLETED");
        assertThat(jdbc.queryForObject("select status from encounters where id = ?", String.class, UUID.fromString(cardioEnc))).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ? and payload::text like ?", Integer.class,
                "%INPATIENT_CONSULTATION:" + cardioReq + "%", "%" + admission + "%")).isEqualTo(1);
        // The cardiologist keeps follow-up access (48 h by policy) to review results.
        assertThat(team.get(admission)).contains(CARDIO);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like ?", Integer.class,
                "%consultation-completed:" + cardioReq + "%")).isGreaterThanOrEqualTo(1);

        // Unified timeline of this admission: every doctor's encounter, order, problem and consultation (other admissions left out).
        String events = call("GET", "/api/v1/treatments/internal/history/events?patientId=%s&hospitalId=%s&admissionId=%s&limit=100"
                .formatted(patientOf.get(admission), HOSPITAL, admission), service(), null, 200);
        assertThat(JsonPath.<List<String>>read(events, "$.data.events[*].eventType"))
                .contains("ENCOUNTER_STARTED", "PROBLEM_ADDED", "CONSULTATION_REQUESTED", "CONSULTATION_COMPLETED");
        assertThat(JsonPath.<List<String>>read(events, "$.data.events[*].actorName")).contains("Dr. TEST Cardio", "Dr. TEST Attending");
        String other = call("GET", "/api/v1/treatments/internal/history/events?patientId=%s&hospitalId=%s&admissionId=%s&limit=100"
                .formatted(patientOf.get(admission), HOSPITAL, otherAdmission), service(), null, 200);
        assertThat(JsonPath.<List<Object>>read(other, "$.data.events")).isEmpty();

        // J. Discharge: the summary source carries problems and every consultation; open requests are closed.
        String source = call("GET", "/api/v1/treatments/internal/summary-source/admissions/" + admission, service(), null, 200);
        assertThat(JsonPath.<List<String>>read(source, "$.data.problems[*].code")).contains("J18.9", "E11.9", "N18.3", "R07.9");
        assertThat(JsonPath.<List<String>>read(source, "$.data.consultations[*].toDepartmentName"))
                .contains("TEST Cardiology", "TEST Nephrology", "TEST Endocrinology");
        assertThat(JsonPath.<List<String>>read(source, "$.data.encounters[*].encounter.doctorName"))
                .contains("Dr. TEST Attending", "Dr. TEST Cardio", "Dr. TEST Nephro", "Dr. TEST Endo");
        call("POST", "/api/v1/treatments/internal/nursing/admissions/" + admission + "/close", service(), null, 200);
        assertThat(jdbc.queryForList("select status from referrals where admission_id = ? order by created_at", String.class, admission))
                .containsExactly("COMPLETED", "CLOSED", "CLOSED", "CLOSED");
        assertThat(jdbc.queryForObject("select closed_reason from referrals where id = ?", String.class, UUID.fromString(nephroReq)))
                .isEqualTo("Patient discharged");
        // Events are append-only.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("delete from referral_events where referral_id = ?", UUID.fromString(cardioReq)))
                .hasMessageContaining("append-only");
        assertThat(ecg).isNotBlank();
        assertThat(pneumonia).isNotBlank();
    }
}

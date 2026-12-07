package com.tattvamedha.moms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.ClinicianRef;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.records.summary.SummarySources;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Phase 23: OPD Visit Summary and IPD Discharge Summary — draft, finalize, PDF, amendment, patient access and the
 * rules that keep them truthful. The owning services are replaced by synthetic source records. Requires MOMS_IT_DB_URL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ClinicalSummaryIT {

    static final Path ROOT;

    static {
        try {
            ROOT = Files.createTempDirectory("moms-summary-it");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.files.storage-root", ROOT::toString);
        r.add("moms.files.cleanup-initial-delay-ms", () -> "86400000");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();
    static final UUID DOCTOR = UUID.randomUUID();
    static final UUID NURSE = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean SummarySources sources;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean PatientSelfAccess selfAccess;

    UUID patient;
    UUID encounter;
    UUID admission;
    /** Mutable source records: tests change them to show that drafts must be refreshed. */
    Map<String, Object> admissionRecord;
    Map<String, Object> treatmentRecord;

    static RequestPostProcessor staff(UUID staffId, String name, UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("staffId", staffId.toString())
                        .claim("username", name).claim("displayName", name))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static RequestPostProcessor doctor() {
        return staff(DOCTOR, "Dr. TEST Summary", HOSPITAL, "clinical.summary.read", "clinical.summary.draft", "clinical.summary.finalize");
    }

    static RequestPostProcessor nurse() {
        return staff(NURSE, "TEST Nurse", HOSPITAL, "clinical.summary.read");
    }

    static RequestPostProcessor patientApp() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("patient.self.read")));
    }

    @BeforeEach
    void sources() {
        patient = UUID.randomUUID();
        encounter = UUID.randomUUID();
        admission = UUID.randomUUID();
        when(sources.hospital(any())).thenReturn(Map.of("hospitalName", "TEST Medispring Hospital", "addressLine1", "1 Test Road",
                "city", "Hyderabad", "state", "Telangana", "postalCode", "500001", "phone", "+91 00000 00000", "timezone", "Asia/Kolkata"));
        when(sources.patient(any(), eq(patient))).thenReturn(Map.of("fullName", "TEST Ravi Testpatient", "uhid", "UHID-TEST-23",
                "mrn", "MRN-T23", "gender", "MALE", "dateOfBirth", "1984-05-01"));
        when(sources.signatureBlock(any(), any())).thenReturn(Map.of("displayName", "Dr. TEST Summary", "specialty", "General Medicine",
                "registrationNumber", "TEST-REG-123", "registrationCouncil", "TEST Council", "registrationVerified", true));
        when(sources.logo(any())).thenReturn(null);
        when(sources.lab(any(), anyList())).thenReturn(List.of(
                Map.of("testName", "TEST Complete blood count", "status", "VERIFIED", "verifiedAt", Instant.now().toString(),
                        "verifiedBy", "TEST Pathologist", "critical", false, "results", List.of(Map.of("parameter", "Haemoglobin",
                                "value", "13.2", "unit", "g/dL", "referenceRange", "13-17", "flag", "NORMAL"))),
                Map.of("testName", "TEST Blood culture", "status", "RECEIVED", "orderedAt", Instant.now().toString())));
        when(sources.radiology(any(), anyList())).thenReturn(List.of());
        when(references.clinician(any(), eq(DOCTOR), any(), anyList())).thenReturn(new ClinicianRef(DOCTOR, TENANT, "Dr. TEST Summary",
                "DOCTOR", "ACTIVE", true, true, List.of()));
        when(selfAccess.select(any())).thenReturn(List.of(new PatientSelfAccess.Link(patient, TENANT)));
        when(selfAccess.require(any())).thenAnswer(inv -> {
            if (patient.equals(inv.getArgument(0))) {
                return new PatientSelfAccess.Link(patient, TENANT);
            }
            throw new ResourceNotFoundException("PATIENT_NOT_FOUND", "This patient is not linked to your app.");
        });
        // OPD encounter, completed.
        Map<String, Object> enc = new LinkedHashMap<>(Map.of("id", encounter.toString(), "encounterNumber", "ENC-TEST-23",
                "encounterType", "OPD", "status", "COMPLETED", "patientId", patient.toString(), "startedAt", Instant.now().minusSeconds(3600).toString(),
                "completedAt", Instant.now().toString(), "departmentName", "General Medicine", "doctorName", "Dr. TEST Summary",
                "chiefComplaint", "TEST fever for 2 days"));
        enc.put("followUpInstructions", "TEST: drink fluids");
        enc.put("followUpDate", "2026-12-07");
        String seen = Instant.now().minusSeconds(1800).toString(); // stable: the records do not change between reads
        when(sources.encounter(any(), eq(encounter))).thenAnswer(inv -> Map.of("detail", Map.of("encounter", enc,
                "vitals", List.of(Map.of("recordedAt", seen, "temperatureCelsius", 38.4, "pulseRate", 92)),
                "diagnoses", List.of(Map.of("diagnosisType", "PROVISIONAL", "icd10Code", "R50.9", "description", "TEST Fever",
                                "status", "ACTIVE", "primaryDiagnosis", true),
                        Map.of("diagnosisType", "FINAL", "description", "TEST wrong entry", "status", "ENTERED_IN_ERROR")),
                "orders", List.of(), "plans", List.of(), "referrals", List.of(),
                "prescriptions", List.of(Map.of("prescription", Map.of("prescriptionNumber", "RX-TEST-1", "prescriberName", "Dr. TEST Summary",
                                "status", "ISSUED", "issuedAt", seen),
                        "items", List.of(Map.of("medicineName", "Testamol", "strength", "500 mg", "dosageForm", "tablet", "dose", "1 tablet",
                                "route", "ORAL", "frequency", "TEST three times daily", "durationDays", 3))))),
                "procedures", List.of()));
        // Admission, discharge started; one medicine given twice, one never given.
        admissionRecord = new LinkedHashMap<>();
        Map<String, Object> adm = new LinkedHashMap<>();
        adm.put("admissionNumber", "IPD-TEST-23");
        adm.put("patientId", patient.toString());
        adm.put("status", "DISCHARGE_INITIATED");
        adm.put("admittedAt", Instant.now().minus(10, ChronoUnit.DAYS).toString());
        adm.put("dischargeInitiatedAt", Instant.now().toString());
        adm.put("attendingDoctorName", "Dr. TEST Summary");
        adm.put("admissionType", "EMERGENCY");
        adm.put("provisionalDiagnosis", "TEST acute febrile illness");
        adm.put("finalDiagnosis", "TEST dengue fever");
        adm.put("dischargeSummary", "TEST: treated with fluids, improved.");
        admissionRecord.put("admission", adm);
        admissionRecord.put("departmentName", "General Medicine");
        admissionRecord.put("rounds", List.of(Map.of("id", UUID.randomUUID().toString(), "roundAt", Instant.now().minus(9, ChronoUnit.DAYS).toString(),
                "doctorName", "Dr. TEST Summary", "doctorRelation", "ATTENDING", "patientCondition", "IMPROVING", "assessment", "TEST improving")));
        admissionRecord.put("bedHistory", List.of(Map.of("wardName", "TEST General Ward", "occupiedAt", Instant.now().minus(10, ChronoUnit.DAYS).toString())));
        admissionRecord.put("observations", List.of(Map.of("observationType", "VITALS", "observedAt", Instant.now().minus(5, ChronoUnit.DAYS).toString(),
                "summary", "TEST BP 120/80")));
        treatmentRecord = new LinkedHashMap<>();
        treatmentRecord.put("encounters", List.of(Map.of("encounter", Map.of("id", UUID.randomUUID().toString(), "chiefComplaint", "TEST fever",
                "historyOfPresentIllness", "TEST 3 days of fever"))));
        treatmentRecord.put("medications", Map.of("lines", List.of(
                med("Testamol", "ACTIVE", 2),
                med("TEST Ondansetron", "DISCONTINUED", 0))));
        treatmentRecord.put("infusions", List.of());
        treatmentRecord.put("procedures", List.of());
        // Phase 25: problem list and specialist consultations of the admission.
        treatmentRecord.put("problems", List.of(
                Map.of("code", "A90", "description", "TEST Dengue fever", "classification", "PRIMARY", "certainty", "CONFIRMED", "status", "RESOLVED",
                        "recordedByName", "Dr. TEST Summary", "responsibleDepartmentName", "General Medicine"),
                Map.of("code", "N17.9", "description", "TEST Acute kidney injury", "classification", "SECONDARY", "certainty", "PROVISIONAL",
                        "status", "ACTIVE", "recordedByName", "Dr. TEST Nephro", "responsibleDepartmentName", "TEST Nephrology"),
                Map.of("description", "TEST wrong entry", "classification", "SECONDARY", "certainty", "PROVISIONAL", "status", "ENTERED_IN_ERROR")));
        java.util.Map<String, Object> done = new LinkedHashMap<>(Map.of("toDepartmentName", "TEST Nephrology", "toDoctorName", "Dr. TEST Nephro",
                "requestingDoctorName", "Dr. TEST Summary", "reason", "TEST: creatinine rising", "status", "COMPLETED",
                "findings", "TEST: pre-renal AKI", "recommendations", "TEST: IV fluids, repeat creatinine"));
        done.put("completedAt", Instant.now().minus(3, ChronoUnit.DAYS).toString());
        done.put("relatedProblem", "TEST Acute kidney injury");
        treatmentRecord.put("consultations", List.of(done, Map.of("toDepartmentName", "TEST Cardiology", "reason", "TEST: ECG change",
                "status", "CLOSED", "closedReason", "Patient discharged")));
        when(sources.admission(any(), eq(admission))).thenAnswer(inv -> admissionRecord);
        when(sources.admissionTreatment(any(), eq(admission), any())).thenAnswer(inv -> treatmentRecord);
    }

    static Map<String, Object> med(String name, String status, int given) {
        return Map.of("itemId", UUID.randomUUID().toString(), "medicineName", name, "dose", "1 tablet", "route", "ORAL", "frequency", "TEST",
                "prescriberName", "Dr. TEST Summary", "signedAt", Instant.now().minus(9, ChronoUnit.DAYS).toString(), "orderStatus", status,
                "pharmacyStatus", "DISPENSED", "nursing", Map.of("given", given, "held", 0, "refused", 0, "missed", 0));
    }

    String call(String method, String url, RequestPostProcessor who, String body, int expected) throws Exception {
        var req = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> get(url);
        };
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req.with(who)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    byte[] pdf(String url, RequestPostProcessor who) throws Exception {
        return mvc.perform(get(url).with(who)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    /** All text shown by the PDF's compressed page streams (good enough to check what a page says). */
    static String pdfText(byte[] pdf) throws Exception {
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("/FlateDecode /Length (\\d+) >>\nstream\n").matcher(raw);
        while (m.find()) {
            int start = m.end();
            byte[] data = Arrays.copyOfRange(pdf, start, start + Integer.parseInt(m.group(1)));
            Inflater inf = new Inflater();
            inf.setInput(data);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && inf.needsInput()) {
                    break;
                }
                o.write(buf, 0, n);
            }
            Matcher t = Pattern.compile("\\(((?:\\\\.|[^\\\\)])*)\\) Tj").matcher(o.toString(StandardCharsets.ISO_8859_1));
            while (t.find()) {
                out.append(t.group(1).replace("\\(", "(").replace("\\)", ")")).append('\n');
            }
        }
        return out.toString();
    }

    static String sha(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    @Test
    void opdVisitSummaryDraftFinalizePatientAccess() throws Exception {
        String base = "/api/v1/records/summaries";
        // Only staff who prepare summaries can start one.
        call("POST", base, nurse(), "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(encounter), 403);
        String draft = call("POST", base, doctor(), "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(encounter), 200);
        String id = JsonPath.read(draft, "$.data.summary.id");
        assertThat((String) JsonPath.read(draft, "$.data.summary.status")).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(draft, "$.data.summary.summaryNumber")).isEqualTo("VS-ENC-TEST-23");
        assertThat((String) JsonPath.read(draft, "$.data.input.advice")).isEqualTo("TEST: drink fluids");
        // Entered-in-error diagnoses are not carried; pending investigations are listed as pending.
        assertThat(JsonPath.<List<String>>read(draft, "$.data.snapshot.diagnoses[*].description")).containsExactly("TEST Fever");
        assertThat(JsonPath.<List<String>>read(draft, "$.data.snapshot.pending[*].name")).containsExactly("TEST Blood culture");
        assertThat(JsonPath.<List<String>>read(draft, "$.data.snapshot.lab[*].testName")).containsExactly("TEST Complete blood count");
        // Asking again opens the same draft.
        assertThat((String) JsonPath.read(call("POST", base, doctor(), "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(encounter), 200),
                "$.data.summary.id")).isEqualTo(id);

        // Drafts: hidden from staff who only read summaries and from the patient.
        call("GET", base + "/" + id, nurse(), null, 403);
        assertThat(JsonPath.<List<Object>>read(call("GET", base + "?patientId=" + patient, nurse(), null, 200), "$.data.content")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(call("GET", "/api/v1/records/me/summaries", patientApp(), null, 200), "$.data")).isEmpty();
        call("GET", "/api/v1/records/me/summaries/" + id + "/pdf", patientApp(), null, 404);
        // The draft preview is marked DRAFT.
        byte[] preview = pdf(base + "/" + id + "/pdf", doctor());
        assertThat(new String(preview, 0, 8, StandardCharsets.ISO_8859_1)).startsWith("%PDF-1.4");
        String previewText = pdfText(preview);
        assertThat(previewText).contains("DRAFT", "OPD Visit Summary", "TEST Ravi Testpatient", "UHID-TEST-23", "TEST Fever", "Testamol 500 mg tablet",
                "TEST Blood culture", "not valid for clinical use").doesNotContain("TEST wrong entry");

        // The doctor edits the advice; a stale screen cannot overwrite it.
        long rv = ((Number) JsonPath.read(draft, "$.data.rowVersion")).longValue();
        String saved = call("PUT", base + "/" + id + "/input", doctor(), "{\"rowVersion\":%d,\"input\":{\"advice\":\"TEST: rest and fluids\",\"followUpDate\":\"2026-12-07\",\"x\":\"ignored\"}}".formatted(rv), 200);
        assertThat((String) JsonPath.read(saved, "$.data.input.advice")).isEqualTo("TEST: rest and fluids");
        assertThat(JsonPath.<Map<String, Object>>read(saved, "$.data.input")).doesNotContainKey("x"); // unknown fields are dropped
        call("PUT", base + "/" + id + "/input", doctor(), "{\"rowVersion\":%d,\"input\":{\"advice\":\"stale\"}}".formatted(rv), 409);
        long rv2 = ((Number) JsonPath.read(saved, "$.data.rowVersion")).longValue();

        // Only a doctor with the finalize right signs it.
        call("POST", base + "/" + id + "/finalize", nurse(), "{\"rowVersion\":%d}".formatted(rv2), 403);
        String fin = call("POST", base + "/" + id + "/finalize", doctor(), "{\"rowVersion\":%d}".formatted(rv2), 200);
        assertThat((String) JsonPath.read(fin, "$.data.summary.status")).isEqualTo("FINAL");
        assertThat((String) JsonPath.read(fin, "$.data.summary.finalizedByName")).isEqualTo("Dr. TEST Summary");
        assertThat((String) JsonPath.read(fin, "$.data.signature.registrationNumber")).isEqualTo("TEST-REG-123");
        String key = jdbc.queryForObject("select pdf_storage_key from clinical_summaries where id = ?", String.class, UUID.fromString(id));
        assertThat(key).startsWith("patients/" + patient + "/summaries/");
        byte[] stored = Files.readAllBytes(ROOT.resolve(key));
        assertThat(sha(stored)).isEqualTo(jdbc.queryForObject("select pdf_sha256 from clinical_summaries where id = ?", String.class, UUID.fromString(id)));
        String finalText = pdfText(stored);
        assertThat(finalText).contains("TEST: rest and fluids", "Registration TEST-REG-123", "Final").doesNotContain("DRAFT");
        // The patient's Swastya accounts (own and family) are told the summary is ready (local QA 5 Dec 2026).
        var notice = jdbc.queryForMap("select payload->>'type' as type, payload->'metadata'->>'patientId' as patient, "
                + "payload->'commonVariables'->>'summaryKind' as kind from outbox_events where aggregate_id = ? "
                + "and event_type = 'NOTIFICATION_RECORD_SUMMARY_READY'", UUID.fromString(id));
        assertThat(notice.get("patient")).isEqualTo(String.valueOf(patient));
        assertThat(notice.get("kind")).isEqualTo("Visit summary");
        // A final version cannot be edited, and a second "prepare" points to Amend.
        call("PUT", base + "/" + id + "/input", doctor(), "{\"rowVersion\":%d,\"input\":{}}".formatted(rv2), 409);
        assertThat((String) JsonPath.read(call("POST", base, doctor(), "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(encounter), 409), "$.code"))
                .isEqualTo("SUMMARY_ALREADY_FINAL");

        // Readers and the patient now see it; the patient downloads exactly the stored file.
        assertThat(JsonPath.<List<String>>read(call("GET", base + "?patientId=" + patient, nurse(), null, 200), "$.data.content[*].id")).containsExactly(id);
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/records/me/summaries", patientApp(), null, 200), "$.data[*].id")).containsExactly(id);
        assertThat(sha(pdf("/api/v1/records/me/summaries/" + id + "/pdf", patientApp()))).isEqualTo(sha(stored));
        // Another hospital cannot open it.
        call("GET", base + "/" + id, staff(DOCTOR, "Dr. Other", OTHER_HOSPITAL, "clinical.summary.read"), null, 404);
    }

    @Test
    void opdSummaryOnlyForACompletedOutpatientVisit() throws Exception {
        UUID inpatient = UUID.randomUUID();
        when(sources.encounter(any(), eq(inpatient))).thenReturn(Map.of("detail", Map.of("encounter", Map.of("id", inpatient.toString(),
                "encounterType", "IPD", "status", "COMPLETED", "admissionId", admission.toString(), "patientId", patient.toString()))));
        UUID open = UUID.randomUUID();
        when(sources.encounter(any(), eq(open))).thenReturn(Map.of("detail", Map.of("encounter", Map.of("id", open.toString(),
                "encounterType", "OPD", "status", "IN_PROGRESS", "patientId", patient.toString()))));
        assertThat((String) JsonPath.read(call("POST", "/api/v1/records/summaries", doctor(),
                "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(inpatient), 422), "$.code")).isEqualTo("NOT_AN_OUTPATIENT_VISIT");
        assertThat((String) JsonPath.read(call("POST", "/api/v1/records/summaries", doctor(),
                "{\"summaryType\":\"OPD_VISIT_SUMMARY\",\"sourceId\":\"%s\"}".formatted(open), 422), "$.code")).isEqualTo("VISIT_NOT_COMPLETED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ipdDischargeSummaryIsCompleteTruthfulAndVersioned() throws Exception {
        String base = "/api/v1/records/summaries";
        // Not before the doctor starts the discharge.
        ((Map<String, Object>) admissionRecord.get("admission")).put("status", "ADMITTED");
        assertThat((String) JsonPath.read(call("POST", base, doctor(), "{\"summaryType\":\"IPD_DISCHARGE_SUMMARY\",\"sourceId\":\"%s\"}".formatted(admission), 422),
                "$.code")).isEqualTo("ADMISSION_NOT_DISCHARGED");
        ((Map<String, Object>) admissionRecord.get("admission")).put("status", "DISCHARGE_INITIATED");

        String draft = call("POST", base, doctor(), "{\"summaryType\":\"IPD_DISCHARGE_SUMMARY\",\"sourceId\":\"%s\"}".formatted(admission), 200);
        String id = JsonPath.read(draft, "$.data.summary.id");
        assertThat((Integer) JsonPath.read(draft, "$.data.snapshot.admission.lengthOfStayDays")).isEqualTo(10);
        assertThat((String) JsonPath.read(draft, "$.data.input.hospitalCourse")).isEqualTo("TEST: treated with fluids, improved.");
        // The medicine never given is shown with no doses, not as given.
        byte[] ipdPdf = pdf(base + "/" + id + "/pdf", doctor());
        String sampleDir = System.getenv("MOMS_IT_SAMPLE_DIR");
        if (sampleDir != null && !sampleDir.isBlank()) {
            java.nio.file.Files.write(java.nio.file.Path.of(sampleDir, "SAMPLE_IPD_Discharge_Summary_multispecialty_synthetic.pdf"), ipdPdf);
        }
        String text = pdfText(ipdPdf);
        assertThat(text).contains("Problems treated during this admission", "TEST Acute kidney injury", "Specialist consultations",
                "TEST: pre-renal AKI", "TEST: IV fluids, repeat creatinine", "Consultations not completed during the admission", "Patient discharged")
                .doesNotContain("TEST wrong entry");
        assertThat(text).contains("IPD Discharge Summary", "TEST Ondansetron", "No doses recorded", "Given 2", "TEST dengue fever",
                "TEST Blood culture", "a dose is shown as given only when a nurse recorded it");

        // Required clinician sections before signing.
        long rv = ((Number) JsonPath.read(draft, "$.data.rowVersion")).longValue();
        String incomplete = call("POST", base + "/" + id + "/finalize", doctor(), "{\"rowVersion\":%d}".formatted(rv), 422);
        assertThat((String) JsonPath.read(incomplete, "$.message")).contains("condition at discharge", "discharge medicines", "pending reports");
        String saved = call("PUT", base + "/" + id + "/input", doctor(), """
                {"rowVersion":%d,"input":{"hospitalCourse":"TEST: IV fluids for 3 days; afebrile from day 4.","conditionAtDischarge":"TEST: stable, afebrile",
                 "dischargeMedications":[{"medicine":"Testamol 500 mg","dose":"1 tablet","route":"ORAL","frequency":"TEST if fever","duration":"3 days"}],
                 "pendingReportsFollowUp":"TEST: attending doctor reviews the blood culture at follow-up"}}""".formatted(rv), 200);
        long rv2 = ((Number) JsonPath.read(saved, "$.data.rowVersion")).longValue();

        // The records change after the draft was prepared (a late round): finalizing is refused until it is refreshed.
        List<Map<String, Object>> rounds = new ArrayList<>((List<Map<String, Object>>) admissionRecord.get("rounds"));
        rounds.add(Map.of("id", UUID.randomUUID().toString(), "roundAt", Instant.now().minus(1, ChronoUnit.HOURS).toString(), "doctorName", "Dr. TEST Late",
                "doctorRelation", "OTHER", "patientCondition", "STABLE", "assessment", "TEST fit for discharge"));
        admissionRecord.put("rounds", rounds);
        assertThat((String) JsonPath.read(call("POST", base + "/" + id + "/finalize", doctor(), "{\"rowVersion\":%d}".formatted(rv2), 409), "$.code"))
                .isEqualTo("SOURCES_CHANGED");
        String refreshed = call("POST", base + "/" + id + "/refresh", doctor(), null, 200);
        assertThat(JsonPath.<List<String>>read(refreshed, "$.data.snapshot.rounds[*].doctorName")).contains("Dr. TEST Late");
        assertThat((String) JsonPath.read(refreshed, "$.data.input.conditionAtDischarge")).isEqualTo("TEST: stable, afebrile"); // doctor's text kept
        String v1 = call("POST", base + "/" + id + "/finalize", doctor(), "{\"rowVersion\":%d}".formatted(
                ((Number) JsonPath.read(refreshed, "$.data.rowVersion")).longValue()), 200);
        assertThat((String) JsonPath.read(v1, "$.data.summary.status")).isEqualTo("FINAL");
        String v1Key = jdbc.queryForObject("select pdf_storage_key from clinical_summaries where id = ?", String.class, UUID.fromString(id));
        byte[] v1Pdf = Files.readAllBytes(ROOT.resolve(v1Key));
        assertThat(pdfText(v1Pdf)).contains("TEST fit for discharge", "TEST: stable, afebrile", "Testamol 500 mg", "TEST: attending doctor reviews");

        // Amendment: reason required; v1 stays the patient's version until v2 is signed; then v1 is superseded, unchanged.
        call("POST", base + "/" + id + "/amend", doctor(), "{\"reason\":\"\"}", 400);
        call("POST", base + "/" + id + "/amend", nurse(), "{\"reason\":\"x\"}", 403);
        String v2 = call("POST", base + "/" + id + "/amend", doctor(), "{\"reason\":\"TEST: correct the follow-up advice\"}", 200);
        String v2Id = JsonPath.read(v2, "$.data.summary.id");
        assertThat((Integer) JsonPath.read(v2, "$.data.summary.version")).isEqualTo(2);
        assertThat((String) JsonPath.read(v2, "$.data.input.hospitalCourse")).isEqualTo("TEST: IV fluids for 3 days; afebrile from day 4.");
        call("POST", base + "/" + id + "/amend", doctor(), "{\"reason\":\"again\"}", 409);
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/records/me/summaries", patientApp(), null, 200), "$.data[*].id")).containsExactly(id);
        String v2saved = call("PUT", base + "/" + v2Id + "/input", doctor(), """
                {"rowVersion":%d,"input":{"hospitalCourse":"TEST: IV fluids for 3 days; afebrile from day 4.","conditionAtDischarge":"TEST: stable, afebrile",
                 "noDischargeMedications":true,"dischargeAdvice":"TEST: corrected advice","pendingReportsFollowUp":"TEST: attending doctor"}}"""
                .formatted(((Number) JsonPath.read(v2, "$.data.rowVersion")).longValue()), 200);
        String v2fin = call("POST", base + "/" + v2Id + "/finalize", doctor(), "{\"rowVersion\":%d}".formatted(
                ((Number) JsonPath.read(v2saved, "$.data.rowVersion")).longValue()), 200);
        assertThat(JsonPath.<List<String>>read(v2fin, "$.data.versions[*].status")).containsExactly("FINAL", "SUPERSEDED");
        assertThat(JsonPath.<List<String>>read(v2fin, "$.data.events[*].event")).contains("GENERATED", "FINALIZED", "AMENDMENT_STARTED", "SUPERSEDED");
        assertThat(sha(Files.readAllBytes(ROOT.resolve(v1Key)))).isEqualTo(sha(v1Pdf)); // the signed v1 file never changed
        assertThat(sha(pdf(base + "/" + id + "/pdf", nurse()))).isEqualTo(sha(v1Pdf)); // v1 is still served exactly as signed
        assertThat(pdfText(pdf(base + "/" + v2Id + "/pdf", nurse()))).contains("TEST: corrected advice", "Amendment of an earlier version",
                "No medicines to continue after discharge");
        assertThat(JsonPath.<List<String>>read(call("GET", "/api/v1/records/me/summaries", patientApp(), null, 200), "$.data[*].id")).containsExactly(v2Id);
    }
}

package com.tattvamedha.moms.records.summary;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Phase 23: turns the source records of one OPD encounter or one admission into the snapshot a summary shows.
 *
 * <p>Rules that keep the document truthful:
 * <ul>
 *   <li>Scope: only the given encounter, or the encounters of the given admission — never the patient's other visits.</li>
 *   <li>Medicines: administration counts come only from recorded nursing events; nothing is "given" because it was
 *       prescribed or dispensed.</li>
 *   <li>Investigations: values / impressions only from verified reports; everything else is listed as pending.</li>
 *   <li>Procedures: only performed ones appear as procedures; ordered-only ones are pending.</li>
 *   <li>Diagnoses entered in error or superseded are left out; cancelled prescriptions and orders are left out.</li>
 *   <li>Rounds written down for a doctor and not yet confirmed are marked so; nurse notes are summarised as counts.</li>
 * </ul>
 */
@Component
public class SummaryAssembler {

    public static final String OPD = "OPD_VISIT_SUMMARY";
    public static final String IPD = "IPD_DISCHARGE_SUMMARY";

    private final SummarySources sources;

    public SummaryAssembler(SummarySources sources) {
        this.sources = sources;
    }

    /** What a draft is made from. */
    public record Assembled(UUID patientId, String summaryNumber, String patientName, String patientUhid, String departmentName,
                            String doctorName, Instant periodStart, Instant periodEnd, Map<String, Object> snapshot,
                            Map<String, Object> defaultInput) {
    }

    // ================================================================== OPD

    public Assembled opd(Scope scope, UUID encounterId) {
        Map<String, Object> src = sources.encounter(scope, encounterId);
        Map<String, Object> detail = map(src, "detail");
        Map<String, Object> e = map(detail, "encounter");
        if (str(e, "admissionId") != null || "IPD".equals(str(e, "encounterType"))) {
            throw new BusinessRuleException("NOT_AN_OUTPATIENT_VISIT",
                    "This consultation belongs to an admission. Use the IPD discharge summary of the admission.");
        }
        if (!"COMPLETED".equals(str(e, "status"))) {
            throw new BusinessRuleException("VISIT_NOT_COMPLETED", "Complete the consultation before preparing its visit summary.");
        }
        UUID patientId = UUID.fromString(str(e, "patientId"));
        List<UUID> encounters = List.of(encounterId);
        Map<String, Object> snap = common(scope, OPD, patientId, instant(str(e, "startedAt")));
        Map<String, Object> visit = new LinkedHashMap<>();
        visit.put("encounterId", encounterId.toString());
        visit.put("encounterNumber", str(e, "encounterNumber"));
        visit.put("encounterType", str(e, "encounterType"));
        visit.put("status", str(e, "status"));
        visit.put("startedAt", str(e, "startedAt"));
        visit.put("completedAt", str(e, "completedAt"));
        visit.put("departmentName", str(e, "departmentName"));
        visit.put("doctorId", str(e, "doctorId"));
        visit.put("doctorName", str(e, "doctorName"));
        visit.put("appointmentId", str(e, "appointmentId"));
        snap.put("visit", visit);
        snap.put("chiefComplaint", str(e, "chiefComplaint"));
        snap.put("history", str(e, "historyOfPresentIllness"));
        snap.put("examination", str(e, "examinationNotes"));
        snap.put("vitals", vitals(list(detail, "vitals")));
        snap.put("diagnoses", diagnoses(list(detail, "diagnoses")));
        snap.put("prescriptions", prescriptions(List.of(detail)));
        investigations(scope, snap, encounters, list(detail, "orders"), list(src, "procedures"));
        snap.put("plans", plans(List.of(detail)));
        snap.put("referrals", referrals(List.of(detail)));
        Map<String, Object> follow = new LinkedHashMap<>();
        follow.put("date", str(e, "followUpDate"));
        follow.put("instructions", str(e, "followUpInstructions"));
        snap.put("followUp", follow);

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("advice", str(e, "followUpInstructions"));
        input.put("followUpDate", str(e, "followUpDate"));
        input.put("additionalNotes", null);
        String number = "VS-" + Objects.requireNonNullElse(str(e, "encounterNumber"), encounterId.toString().substring(0, 8));
        return new Assembled(patientId, number, str(map(snap, "patient"), "name"), str(map(snap, "patient"), "uhid"),
                str(e, "departmentName"), str(e, "doctorName"), instant(str(e, "startedAt")),
                instant(Objects.requireNonNullElse(str(e, "completedAt"), str(e, "startedAt"))), snap, input);
    }

    // ================================================================== IPD

    public Assembled ipd(Scope scope, UUID admissionId) {
        Map<String, Object> detail = sources.admission(scope, admissionId);
        Map<String, Object> a = map(detail, "admission");
        String status = str(a, "status");
        if (!Set.of("DISCHARGE_INITIATED", "DISCHARGED").contains(status)) {
            throw new BusinessRuleException("ADMISSION_NOT_DISCHARGED",
                    "The discharge summary is prepared once the doctor has started the discharge.");
        }
        UUID patientId = UUID.fromString(str(a, "patientId"));
        UUID admittingEncounter = uuid(str(a, "encounterId"));
        Map<String, Object> treatment = sources.admissionTreatment(scope, admissionId, admittingEncounter);
        List<Map<String, Object>> encounterDetails = list(treatment, "encounters");
        List<UUID> encounterIds = encounterDetails.stream().map(d -> uuid(str(map(d, "encounter"), "id"))).filter(Objects::nonNull).toList();
        Instant admitted = instant(str(a, "admittedAt"));
        Instant ended = instant(Objects.requireNonNullElse(str(a, "dischargedAt"), str(a, "dischargeInitiatedAt")));
        Map<String, Object> snap = common(scope, IPD, patientId, admitted);

        Map<String, Object> adm = new LinkedHashMap<>();
        adm.put("admissionId", admissionId.toString());
        adm.put("admissionNumber", str(a, "admissionNumber"));
        adm.put("status", status);
        adm.put("admittedAt", str(a, "admittedAt"));
        adm.put("dischargeInitiatedAt", str(a, "dischargeInitiatedAt"));
        adm.put("dischargedAt", str(a, "dischargedAt"));
        adm.put("departmentName", str(detail, "departmentName"));
        adm.put("attendingDoctorName", str(a, "attendingDoctorName"));
        adm.put("admittingDoctorName", str(a, "admittingDoctorName"));
        adm.put("admissionType", str(a, "admissionType"));
        adm.put("admissionSource", str(a, "admissionSource"));
        adm.put("lengthOfStayDays", lengthOfStay(admitted, ended, zone(map(snap, "hospital"))));
        adm.put("provisionalDiagnosis", str(a, "provisionalDiagnosis"));
        adm.put("finalDiagnosis", str(a, "finalDiagnosis"));
        adm.put("dischargeType", str(a, "dischargeType"));
        adm.put("lastLocation", str(a, "currentLocation") != null ? str(a, "currentLocation") : lastLocation(list(detail, "bedHistory")));
        snap.put("admission", adm);

        Map<String, Object> first = encounterDetails.isEmpty() ? Map.of() : map(encounterDetails.get(0), "encounter");
        snap.put("chiefComplaint", str(first, "chiefComplaint"));
        List<Map<String, Object>> allVitals = new ArrayList<>();
        List<Map<String, Object>> allDiagnoses = new ArrayList<>();
        List<Map<String, Object>> allOrders = new ArrayList<>();
        for (Map<String, Object> d : encounterDetails) {
            allVitals.addAll(list(d, "vitals"));
            allDiagnoses.addAll(list(d, "diagnoses"));
            allOrders.addAll(list(d, "orders"));
        }
        snap.put("diagnoses", diagnoses(allDiagnoses));
        snap.put("problems", problems(list(treatment, "problems")));
        snap.put("consultations", consultations(list(treatment, "consultations")));
        snap.put("rounds", rounds(list(detail, "rounds"), list(detail, "roundAddenda")));
        snap.put("medications", medications(list(map(treatment, "medications"), "lines")));
        snap.put("infusions", infusions(list(treatment, "infusions")));
        investigations(scope, snap, encounterIds, allOrders, list(treatment, "procedures"));
        snap.put("nursing", nursing(list(detail, "observations")));
        List<Map<String, Object>> trend = new ArrayList<>(vitals(allVitals));
        trend.addAll(observationVitals(list(detail, "observations")));
        trend.sort((x, y) -> String.valueOf(x.get("at")).compareTo(String.valueOf(y.get("at"))));
        snap.put("vitalTrend", sample(trend, 12));
        snap.put("wardHistory", wardHistory(list(detail, "bedHistory")));

        Map<String, Object> input = new LinkedHashMap<>();
        input.put("reasonForAdmission", Objects.requireNonNullElse(str(a, "provisionalDiagnosis"), str(first, "chiefComplaint")));
        input.put("relevantHistory", str(first, "historyOfPresentIllness"));
        input.put("hospitalCourse", str(a, "dischargeSummary")); // what the discharging doctor wrote; reviewed before signing
        input.put("conditionAtDischarge", null);
        input.put("dischargeMedications", List.of());
        input.put("noDischargeMedications", false);
        input.put("dischargeAdvice", str(a, "followUpInstructions"));
        input.put("followUpDate", str(a, "followUpDate"));
        input.put("followUpInstructions", null);
        input.put("pendingReportsFollowUp", null);
        String number = "DS-" + Objects.requireNonNullElse(str(a, "admissionNumber"), admissionId.toString().substring(0, 8));
        return new Assembled(patientId, number, str(map(snap, "patient"), "name"), str(map(snap, "patient"), "uhid"),
                str(detail, "departmentName"), str(a, "attendingDoctorName"), admitted, ended, snap, input);
    }

    // ================================================================== shared sections

    private Map<String, Object> common(Scope scope, String type, UUID patientId, Instant at) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("summaryType", type);
        Map<String, Object> h = sources.hospital(scope);
        Map<String, Object> hospital = new LinkedHashMap<>();
        hospital.put("name", str(h, "hospitalName"));
        hospital.put("legalName", str(h, "legalName"));
        hospital.put("registrationNumber", str(h, "registrationNumber"));
        hospital.put("logoFileId", str(h, "logoFileId"));
        hospital.put("timezone", Objects.requireNonNullElse(str(h, "timezone"), "Asia/Kolkata"));
        List<String> address = new ArrayList<>();
        for (String k : List.of("addressLine1", "addressLine2")) {
            if (str(h, k) != null) {
                address.add(str(h, k));
            }
        }
        String cityLine = String.join(", ", java.util.stream.Stream.of(str(h, "city"), str(h, "state"), str(h, "postalCode"))
                .filter(Objects::nonNull).toList());
        if (!cityLine.isBlank()) {
            address.add(cityLine);
        }
        hospital.put("address", String.join(", ", address));
        hospital.put("phone", str(h, "phone"));
        hospital.put("email", str(h, "email"));
        snap.put("hospital", hospital);

        Map<String, Object> p = sources.patient(scope, patientId);
        Map<String, Object> patient = new LinkedHashMap<>();
        patient.put("patientId", patientId.toString());
        patient.put("name", str(p, "fullName"));
        patient.put("uhid", str(p, "uhid"));
        patient.put("mrn", str(p, "mrn"));
        patient.put("gender", str(p, "gender"));
        patient.put("dateOfBirth", str(p, "dateOfBirth"));
        LocalDate dob = str(p, "dateOfBirth") == null ? null : LocalDate.parse(str(p, "dateOfBirth"));
        ZoneId zone = zone(hospital);
        patient.put("ageYears", dob == null || at == null ? null : Period.between(dob, at.atZone(zone).toLocalDate()).getYears());
        snap.put("patient", patient);
        return snap;
    }

    static ZoneId zone(Map<String, Object> hospital) {
        try {
            return ZoneId.of(String.valueOf(hospital.getOrDefault("timezone", "Asia/Kolkata")));
        } catch (Exception e) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    private void investigations(Scope scope, Map<String, Object> snap, List<UUID> encounterIds, List<Map<String, Object>> orders,
                                List<Map<String, Object>> procedures) {
        List<Map<String, Object>> lab = new ArrayList<>();
        List<Map<String, Object>> rad = new ArrayList<>();
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Map<String, Object> o : sources.lab(scope, encounterIds)) {
            if ("VERIFIED".equals(str(o, "status"))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("testName", str(o, "testName"));
                m.put("orderNumber", str(o, "orderNumber"));
                m.put("verifiedAt", str(o, "verifiedAt"));
                m.put("verifiedBy", str(o, "verifiedBy"));
                m.put("critical", Boolean.TRUE.equals(o.get("critical")));
                m.put("results", list(o, "results"));
                lab.add(m);
            } else {
                pending.add(pendingItem("Laboratory", str(o, "testName"), str(o, "orderedAt"), str(o, "status")));
            }
        }
        for (Map<String, Object> o : sources.radiology(scope, encounterIds)) {
            if ("VERIFIED".equals(str(o, "status"))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("examination", str(o, "examination"));
                m.put("modality", str(o, "modality"));
                m.put("performedAt", str(o, "performedAt"));
                m.put("verifiedAt", str(o, "verifiedAt"));
                m.put("verifiedBy", str(o, "verifiedBy"));
                m.put("findings", str(o, "findings"));
                m.put("impression", str(o, "impression"));
                rad.add(m);
            } else {
                pending.add(pendingItem("Radiology", str(o, "examination"), str(o, "orderedAt"), str(o, "status")));
            }
        }
        List<Map<String, Object>> done = new ArrayList<>();
        for (Map<String, Object> p : procedures) {
            String status = str(p, "status");
            if (Set.of("PERFORMED", "REPORTED", "VERIFIED").contains(status)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", str(p, "name"));
                m.put("performedAt", str(p, "performedAt"));
                m.put("performedBy", str(p, "performedBy"));
                m.put("status", status);
                m.put("interpretation", str(p, "interpretation")); // only verified reports carry it
                m.put("verifiedBy", str(p, "verifiedBy"));
                done.add(m);
            } else if (!"CANCELLED".equals(status)) {
                pending.add(pendingItem("Procedure", str(p, "name"), str(p, "orderedAt"), status));
            }
        }
        // Orders not handled by laboratory / radiology / procedures (e.g. a service without a worklist).
        for (Map<String, Object> o : orders) {
            String type = str(o, "orderType");
            String status = str(o, "status");
            if (("NURSING".equals(type) || "DIET".equals(type)) || "CANCELLED".equals(status) || "COMPLETED".equals(status)) {
                continue;
            }
            String name = str(o, "serviceName");
            boolean listed = pending.stream().anyMatch(x -> Objects.equals(x.get("name"), name))
                    || lab.stream().anyMatch(x -> Objects.equals(x.get("testName"), name))
                    || rad.stream().anyMatch(x -> Objects.equals(x.get("examination"), name))
                    || done.stream().anyMatch(x -> Objects.equals(x.get("name"), name));
            if (!listed) {
                pending.add(pendingItem(label(type), name, str(o, "orderedAt"), status));
            }
        }
        snap.put("lab", lab);
        snap.put("radiology", rad);
        snap.put("procedures", done);
        snap.put("pending", pending);
    }

    private static String label(String orderType) {
        return orderType == null ? "Order" : switch (orderType) {
            case "LAB" -> "Laboratory";
            case "RADIOLOGY" -> "Radiology";
            case "PROCEDURE" -> "Procedure";
            default -> orderType;
        };
    }

    private static Map<String, Object> pendingItem(String kind, String name, String orderedAt, String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("name", name);
        m.put("orderedAt", orderedAt);
        m.put("status", status);
        return m;
    }

    static List<Map<String, Object>> vitals(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> v : rows) {
            List<String> parts = new ArrayList<>();
            add(parts, "Temp", v.get("temperatureCelsius"), " C");
            add(parts, "Pulse", v.get("pulseRate"), "/min");
            add(parts, "RR", v.get("respiratoryRate"), "/min");
            if (v.get("systolicBp") != null && v.get("diastolicBp") != null) {
                parts.add("BP " + num(v.get("systolicBp")) + "/" + num(v.get("diastolicBp")) + " mmHg");
            }
            add(parts, "SpO2", v.get("spo2Percent"), "%");
            add(parts, "Weight", v.get("weightKg"), " kg");
            add(parts, "Height", v.get("heightCm"), " cm");
            add(parts, "BMI", v.get("bmi"), "");
            add(parts, "Pain", v.get("painScore"), "/10");
            add(parts, "Glucose", v.get("bloodGlucoseMgDl"), " mg/dL");
            if (!parts.isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("at", str(v, "recordedAt"));
                m.put("text", String.join(" · ", parts));
                out.add(m);
            }
        }
        out.sort((x, y) -> String.valueOf(x.get("at")).compareTo(String.valueOf(y.get("at"))));
        return out;
    }

    private static List<Map<String, Object>> observationVitals(List<Map<String, Object>> observations) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> o : observations) {
            if ("VITALS".equals(str(o, "observationType")) && str(o, "summary") != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("at", str(o, "observedAt"));
                m.put("text", str(o, "summary"));
                out.add(m);
            }
        }
        return out;
    }

    /** First, last and evenly spaced points in between (a trend, not every reading). */
    static List<Map<String, Object>> sample(List<Map<String, Object>> rows, int max) {
        if (rows.size() <= max) {
            return rows;
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < max; i++) {
            out.add(rows.get((int) Math.round(i * (rows.size() - 1) / (double) (max - 1))));
        }
        return out;
    }

    private static void add(List<String> parts, String label, Object value, String unit) {
        if (value != null) {
            parts.add(label + " " + num(value) + unit);
        }
    }

    private static String num(Object v) {
        if (v instanceof BigDecimal b) {
            return b.stripTrailingZeros().toPlainString();
        }
        if (v instanceof Double d) {
            return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(v);
    }

    static List<Map<String, Object>> diagnoses(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> d : rows) {
            String status = str(d, "status");
            if ("ENTERED_IN_ERROR".equals(status) || "SUPERSEDED".equals(status)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", str(d, "diagnosisType"));
            m.put("code", str(d, "icd10Code"));
            m.put("description", str(d, "description"));
            m.put("primary", Boolean.TRUE.equals(d.get("primaryDiagnosis")));
            m.put("status", status);
            m.put("recordedAt", str(d, "createdAt"));
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> prescriptions(List<Map<String, Object>> details) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> d : details) {
            for (Map<String, Object> pv : list(d, "prescriptions")) {
                Map<String, Object> rx = map(pv, "prescription");
                if ("CANCELLED".equals(str(rx, "status"))) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("prescriptionNumber", str(rx, "prescriptionNumber"));
                m.put("prescriberName", str(rx, "prescriberName"));
                m.put("issuedAt", str(rx, "issuedAt"));
                List<Map<String, Object>> items = new ArrayList<>();
                for (Map<String, Object> i : list(pv, "items")) {
                    Map<String, Object> it = new LinkedHashMap<>();
                    it.put("medicine", join(" ", str(i, "medicineName"), str(i, "strength"), str(i, "dosageForm")));
                    it.put("dose", str(i, "dose"));
                    it.put("route", str(i, "route"));
                    it.put("frequency", str(i, "frequency"));
                    it.put("durationDays", i.get("durationDays"));
                    it.put("instructions", str(i, "instructions"));
                    it.put("discontinued", str(i, "discontinuedAt") != null);
                    items.add(it);
                }
                m.put("items", items);
                out.add(m);
            }
        }
        return out;
    }

    private static List<Map<String, Object>> plans(List<Map<String, Object>> details) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> d : details) {
            for (Map<String, Object> p : list(d, "plans")) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("plan", str(p, "plan"));
                m.put("goals", str(p, "goals"));
                out.add(m);
            }
        }
        return out;
    }

    private static List<Map<String, Object>> referrals(List<Map<String, Object>> details) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> d : details) {
            for (Map<String, Object> r : list(d, "referrals")) {
                if ("CANCELLED".equals(str(r, "status"))) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("to", Objects.requireNonNullElse(str(r, "toDoctorName"),
                        Objects.requireNonNullElse(str(r, "toDepartmentName"), str(r, "externalFacility"))));
                m.put("reason", str(r, "reason"));
                m.put("status", str(r, "status"));
                out.add(m);
            }
        }
        return out;
    }

    /** Phase 25: the admission problem list (every condition, with who diagnosed it and its status at discharge). */
    private static List<Map<String, Object>> problems(List<Map<String, Object>> problems) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : problems) {
            if ("ENTERED_IN_ERROR".equals(str(p, "status"))) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", str(p, "code"));
            m.put("description", str(p, "description"));
            m.put("classification", str(p, "classification"));
            m.put("certainty", str(p, "certainty"));
            m.put("status", str(p, "status"));
            m.put("recordedByName", str(p, "recordedByName"));
            m.put("responsibleDepartmentName", str(p, "responsibleDepartmentName"));
            out.add(m);
        }
        return out;
    }

    /** Phase 25: each specialist's contribution, and requests still open when the summary was drafted. */
    private static List<Map<String, Object>> consultations(List<Map<String, Object>> consultations) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> c : consultations) {
            String status = str(c, "status");
            if ("CANCELLED".equals(status) || "DECLINED".equals(status)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("department", str(c, "toDepartmentName"));
            m.put("doctorName", str(c, "toDoctorName"));
            m.put("requestedBy", str(c, "requestingDoctorName"));
            m.put("requestedAt", str(c, "requestedAt"));
            m.put("reason", str(c, "reason"));
            m.put("relatedProblem", str(c, "relatedProblem"));
            m.put("status", status);
            m.put("findings", str(c, "findings"));
            m.put("assessment", str(c, "assessment"));
            m.put("recommendations", str(c, "recommendations"));
            m.put("followUpInstructions", str(c, "followUpInstructions"));
            m.put("completedAt", str(c, "completedAt"));
            m.put("closedReason", str(c, "closedReason"));
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> rounds(List<Map<String, Object>> rounds, List<Map<String, Object>> addenda) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rounds) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("at", str(r, "roundAt"));
            m.put("doctorName", str(r, "doctorName"));
            m.put("relation", str(r, "doctorRelation"));
            m.put("roundType", str(r, "roundType"));
            m.put("condition", str(r, "patientCondition"));
            m.put("findings", str(r, "findings"));
            m.put("assessment", str(r, "assessment"));
            m.put("plan", str(r, "plan"));
            m.put("awaitingConfirmation", Boolean.TRUE.equals(r.get("recordedOnBehalf")) && r.get("confirmedAt") == null);
            String id = str(r, "id");
            m.put("addenda", addenda.stream().filter(x -> Objects.equals(str(x, "roundId"), id)).map(x -> str(x, "note")).toList());
            out.add(m);
        }
        out.sort((x, y) -> String.valueOf(x.get("at")).compareTo(String.valueOf(y.get("at"))));
        return out;
    }

    private static List<Map<String, Object>> medications(List<Map<String, Object>> lines) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            if ("CANCELLED".equals(str(l, "orderStatus"))) {
                continue;
            }
            Map<String, Object> n = map(l, "nursing");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("itemId", str(l, "itemId"));
            m.put("medicine", join(" ", str(l, "medicineName"), str(l, "strength"), str(l, "dosageForm")));
            m.put("dose", str(l, "dose"));
            m.put("route", str(l, "route"));
            m.put("frequency", str(l, "frequency"));
            m.put("prn", Boolean.TRUE.equals(l.get("prn")));
            m.put("infusion", Boolean.TRUE.equals(l.get("infusion")));
            m.put("infusionRate", str(l, "infusionRate"));
            m.put("signedBy", str(l, "prescriberName"));
            m.put("signedAt", str(l, "signedAt"));
            m.put("startAt", str(l, "startAt") != null ? str(l, "startAt") : str(l, "signedAt"));
            m.put("stopAt", str(l, "stopAt"));
            m.put("durationDays", l.get("durationDays"));
            m.put("orderStatus", str(l, "orderStatus"));
            m.put("orderStatusReason", str(l, "orderStatusReason"));
            m.put("pharmacyStatus", str(l, "pharmacyStatus"));
            m.put("given", n.get("given"));
            m.put("held", n.get("held"));
            m.put("refused", n.get("refused"));
            m.put("missed", n.get("missed"));
            Map<String, Object> last = map(n, "last");
            m.put("lastOutcome", str(last, "outcome"));
            m.put("lastAt", str(last, "at"));
            m.put("instructions", str(l, "instructions"));
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> infusions(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> f : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("medicine", str(f, "medicineName"));
            m.put("orderedRate", str(f, "orderedRate"));
            m.put("orderedVolume", str(f, "orderedVolume"));
            m.put("status", str(f, "status"));
            m.put("startedAt", str(f, "startedAt"));
            m.put("startedBy", str(f, "startedByName"));
            m.put("endedAt", str(f, "endedAt"));
            m.put("endReason", str(f, "endReason"));
            m.put("events", list(f, "events").size());
            out.add(m);
        }
        return out;
    }

    /** Nursing care as counts per kind of record, and the last vitals; individual nurse notes stay in the record. */
    private static Map<String, Object> nursing(List<Map<String, Object>> observations) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Map<String, Object> o : observations) {
            counts.merge(String.valueOf(o.get("observationType")), 1L, Long::sum);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("counts", counts);
        return m;
    }

    /** Consecutive stays on the same ward as one line (ward, from, until). */
    private static List<Map<String, Object>> wardHistory(List<Map<String, Object>> beds) {
        List<Map<String, Object>> sorted = new ArrayList<>(beds);
        sorted.sort((x, y) -> String.valueOf(x.get("occupiedAt")).compareTo(String.valueOf(y.get("occupiedAt"))));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> b : sorted) {
            String ward = str(b, "wardName");
            Map<String, Object> last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && Objects.equals(last.get("ward"), ward)) {
                last.put("until", str(b, "releasedAt"));
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ward", ward);
            m.put("from", str(b, "occupiedAt"));
            m.put("until", str(b, "releasedAt"));
            out.add(m);
        }
        return out;
    }

    private static String lastLocation(List<Map<String, Object>> beds) {
        return beds.stream().max((x, y) -> String.valueOf(x.get("occupiedAt")).compareTo(String.valueOf(y.get("occupiedAt"))))
                .map(b -> str(b, "location")).orElse(null);
    }

    /** Length of stay in days: calendar days from admission to discharge in the hospital's time zone, at least 1. */
    static long lengthOfStay(Instant from, Instant to, ZoneId zone) {
        if (from == null || to == null) {
            return 0;
        }
        return Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(from.atZone(zone).toLocalDate(), to.atZone(zone).toLocalDate()));
    }

    // ------------------------------------------------------------------ map helpers

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        return v instanceof Map<?, ?> x ? (Map<String, Object>) x : Map.of();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> list(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        if (!(v instanceof List<?> l)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : l) {
            if (o instanceof Map<?, ?> x) {
                out.add((Map<String, Object>) x);
            }
        }
        return out;
    }

    static String str(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v);
        return s.isBlank() ? null : s;
    }

    static Instant instant(String s) {
        try {
            return s == null ? null : Instant.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    static UUID uuid(String s) {
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String join(String sep, String... parts) {
        return String.join(sep, java.util.Arrays.stream(parts).filter(p -> p != null && !p.isBlank()).toList());
    }
}

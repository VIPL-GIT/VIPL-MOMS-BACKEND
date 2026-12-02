package com.tattvamedha.moms.records.summary;

import static com.tattvamedha.moms.records.summary.SummaryAssembler.list;
import static com.tattvamedha.moms.records.summary.SummaryAssembler.map;
import static com.tattvamedha.moms.records.summary.SummaryAssembler.str;

import com.tattvamedha.moms.common.pdf.PdfWriter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Phase 23: lays a summary out as an A4 PDF from its snapshot (what the records said) and the clinician's text.
 * The same input always gives the same document; a finalized PDF is stored and never rendered again.
 */
public final class SummaryRenderer {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    /** Version facts printed in the footer and the authorisation block. */
    public record Meta(String summaryId, String summaryNumber, int version, String status, Instant generatedAt,
                       Instant finalizedAt, String finalizedByName, Map<String, Object> signature, String amendmentReason) {
    }

    private final Map<String, Object> snap;
    private final Map<String, Object> input;
    private final Meta meta;
    private final ZoneId zone;
    private PdfWriter w;

    private SummaryRenderer(Map<String, Object> snap, Map<String, Object> input, Meta meta) {
        this.snap = snap;
        this.input = input;
        this.meta = meta;
        this.zone = SummaryAssembler.zone(map(snap, "hospital"));
    }

    public static byte[] render(Map<String, Object> snapshot, Map<String, Object> input, Meta meta, byte[] logo) {
        return new SummaryRenderer(snapshot, input, meta).build(logo);
    }

    private byte[] build(byte[] logo) {
        boolean opd = SummaryAssembler.OPD.equals(str(snap, "summaryType"));
        boolean draft = !"FINAL".equals(meta.status()) && !"SUPERSEDED".equals(meta.status());
        Map<String, Object> h = map(snap, "hospital");
        Map<String, Object> p = map(snap, "patient");
        String footer = meta.summaryNumber() + "  |  Version " + meta.version() + "  |  "
                + (draft ? "DRAFT - not signed, not for clinical use" : "SUPERSEDED".equals(meta.status())
                ? "Superseded by a later version" : "Final") + "  |  Report ID " + meta.summaryId();
        w = new PdfWriter(str(h, "name"), nz(str(p, "name")) + "  |  UHID " + nz(str(p, "uhid")), (pg, n) -> footer);
        if (draft) {
            w.watermark("DRAFT");
        } else if ("SUPERSEDED".equals(meta.status())) {
            w.watermark("SUPERSEDED");
        }
        List<String> contact = new ArrayList<>();
        contact.add(str(h, "address"));
        contact.add(join("  |  ", str(h, "phone") == null ? null : "Phone " + str(h, "phone"), str(h, "email")));
        if (str(h, "registrationNumber") != null) {
            contact.add("Registration " + str(h, "registrationNumber"));
        }
        w.letterhead(logo, str(h, "name"), contact, opd ? "OPD Visit Summary" : "IPD Discharge Summary",
                meta.summaryNumber() + "  |  v" + meta.version());
        patientBlock(opd);
        if (opd) {
            opd();
        } else {
            ipd();
        }
        authorisation(draft);
        if (w.hasUnprintableText()) {
            w.notice("Some text is in a script that the fonts installed on this server cannot print; it is shown as "
                    + PdfWriter.UNPRINTABLE + ". The electronic record holds the original text.");
        }
        return w.toBytes();
    }

    // ================================================================== OPD

    private void opd() {
        Map<String, Object> v = map(snap, "visit");
        w.heading("Visit", 30);
        w.keyValues(List.of(kv("Visit date / time", dt(str(v, "startedAt"))), kv("Department", str(v, "departmentName")),
                kv("Consulting doctor", str(v, "doctorName")), kv("Consultation type", human(str(v, "encounterType"))),
                kv("Visit status", human(str(v, "status"))), kv("Completed", dt(str(v, "completedAt")))), 3);
        text("Chief complaints", str(snap, "chiefComplaint"));
        text("Clinical history", str(snap, "history"));
        w.heading("Examination and vitals", 30);
        if (str(snap, "examination") != null) {
            w.paragraph(str(snap, "examination"));
        }
        vitalsTable(list(snap, "vitals"), "No vitals recorded at this visit.");
        diagnosisSection("Diagnosis", list(snap, "diagnoses"), null);
        prescriptionSection();
        investigationSections(true);
        w.heading("Treatment and procedures", 24);
        proceduresBody();
        List<Map<String, Object>> plans = list(snap, "plans");
        if (!plans.isEmpty()) {
            w.subheading("Treatment plan");
            w.bullets(plans.stream().map(x -> join(" - Goals: ", str(x, "plan"), str(x, "goals"))).toList());
        }
        List<Map<String, Object>> referrals = list(snap, "referrals");
        if (!referrals.isEmpty()) {
            w.subheading("Referrals");
            w.bullets(referrals.stream().map(x -> join(": ", "To " + nz(str(x, "to")), str(x, "reason"))).toList());
        }
        w.heading("Advice and follow-up", 24);
        para(str(input, "advice"), "No advice recorded.");
        if (str(input, "followUpDate") != null) {
            w.keyValues(List.<String[]>of(kv("Follow-up date", d(str(input, "followUpDate")))), 3);
        }
        if (str(input, "additionalNotes") != null) {
            w.subheading("Notes");
            w.paragraph(str(input, "additionalNotes"));
        }
    }

    // ================================================================== IPD

    private void ipd() {
        Map<String, Object> a = map(snap, "admission");
        w.heading("Admission details", 40);
        String discharged = str(a, "dischargedAt") != null ? dt(str(a, "dischargedAt"))
                : str(a, "dischargeInitiatedAt") != null ? dt(str(a, "dischargeInitiatedAt")) + " (discharge started)" : "-";
        w.keyValues(List.of(kv("Admission number", str(a, "admissionNumber")), kv("Admitted", dt(str(a, "admittedAt"))),
                kv("Discharged", discharged), kv("Department", str(a, "departmentName")),
                kv("Attending doctor", str(a, "attendingDoctorName")), kv("Admitting doctor", str(a, "admittingDoctorName")),
                kv("Admission type", human(str(a, "admissionType"))), kv("Source", human(str(a, "admissionSource"))),
                kv("Length of stay", a.get("lengthOfStayDays") == null ? "-" : a.get("lengthOfStayDays") + " day(s)"),
                kv("Discharge type", human(str(a, "dischargeType"))), kv("Last ward / bed", str(a, "lastLocation"))), 3);
        text("Admission diagnosis", str(a, "provisionalDiagnosis"));
        w.heading("Final diagnosis", 24);
        para(str(a, "finalDiagnosis"), "Not recorded.");
        List<Map<String, Object>> coded = list(snap, "diagnoses");
        if (!coded.isEmpty()) {
            diagnosisTable(coded);
        }
        problemSection();
        text("Reason for admission", str(input, "reasonForAdmission"));
        text("Relevant history", str(input, "relevantHistory"));
        w.heading("Hospital course", 30);
        para(str(input, "hospitalCourse"), "Not written.");
        List<String> milestones = milestones();
        if (!milestones.isEmpty()) {
            w.subheading("Milestones");
            w.bullets(milestones);
        }
        consultationSection();
        roundsSection();
        medicationSection();
        infusionSection();
        w.heading("Procedures", 24);
        proceduresBody();
        investigationSections(false);
        nursingSection();
        w.heading("Vital sign trend", 30);
        vitalsTable(list(snap, "vitalTrend"), "No vitals recorded during the stay.");
        wardSection();
        w.heading("Condition at discharge", 24);
        para(str(input, "conditionAtDischarge"), "Not recorded.");
        dischargeMedicines();
        w.heading("Discharge advice", 24);
        para(str(input, "dischargeAdvice"), "No advice recorded.");
        w.heading("Follow-up", 24);
        List<String[]> follow = new ArrayList<>();
        follow.add(kv("Follow-up date", d(str(input, "followUpDate"))));
        w.keyValues(follow, 3);
        if (str(input, "followUpInstructions") != null) {
            w.paragraph(str(input, "followUpInstructions"));
        }
        List<Map<String, Object>> pending = list(snap, "pending");
        w.heading("Reports pending at discharge", 20);
        if (pending.isEmpty()) {
            w.paragraph("None.");
        } else {
            pendingTable(pending);
            if (str(input, "pendingReportsFollowUp") != null) {
                w.notice("Follow-up of pending reports: " + str(input, "pendingReportsFollowUp"));
            }
        }
    }

    private List<String> milestones() {
        List<String[]> events = new ArrayList<>(); // at, text
        Map<String, Object> a = map(snap, "admission");
        events.add(new String[]{str(a, "admittedAt"), "Admitted" + (str(a, "departmentName") == null ? "" : " to " + str(a, "departmentName"))});
        List<Map<String, Object>> wards = list(snap, "wardHistory");
        for (int i = 1; i < wards.size(); i++) {
            events.add(new String[]{str(wards.get(i), "from"), "Moved to " + nz(str(wards.get(i), "ward"))});
        }
        for (Map<String, Object> pr : list(snap, "procedures")) {
            events.add(new String[]{str(pr, "performedAt"), "Procedure: " + nz(str(pr, "name"))});
        }
        for (Map<String, Object> f : list(snap, "infusions")) {
            events.add(new String[]{str(f, "startedAt"), "Infusion started: " + nz(str(f, "medicine"))});
        }
        if (str(a, "dischargeInitiatedAt") != null) {
            events.add(new String[]{str(a, "dischargeInitiatedAt"), "Discharge started by the doctor"});
        }
        if (str(a, "dischargedAt") != null) {
            events.add(new String[]{str(a, "dischargedAt"), "Discharged"});
        }
        events.removeIf(e -> e[0] == null);
        events.sort((x, y) -> x[0].compareTo(y[0]));
        return events.stream().map(e -> dt(e[0]) + " - " + e[1]).toList();
    }

    private void roundsSection() {
        List<Map<String, Object>> rounds = list(snap, "rounds");
        w.heading("Doctor rounds", 30);
        if (rounds.isEmpty()) {
            w.paragraph("No rounds recorded.");
            return;
        }
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> r : rounds) {
            String who = nz(str(r, "doctorName")) + (str(r, "relation") == null ? "" : " (" + human(str(r, "relation")) + ")")
                    + (str(r, "roundType") == null || "ROUTINE".equals(str(r, "roundType")) ? "" : "\n" + human(str(r, "roundType")));
            String notes = join("\n", str(r, "assessment") == null ? null : "Assessment: " + str(r, "assessment"),
                    str(r, "plan") == null ? null : "Plan: " + str(r, "plan"),
                    str(r, "assessment") == null && str(r, "plan") == null && str(r, "findings") != null ? "Findings: " + str(r, "findings") : null);
            for (Object add : (List<?>) r.getOrDefault("addenda", List.of())) {
                notes = join("\n", notes, "Addendum: " + add);
            }
            if (Boolean.TRUE.equals(r.get("awaitingConfirmation"))) {
                notes = join("\n", notes, "(Written down for the doctor; not yet confirmed by the doctor.)");
            }
            rows.add(new String[]{dt(str(r, "at")), who, human(str(r, "condition")), notes});
        }
        w.table(new String[]{"Date", "Doctor", "Condition", "Assessment and decisions"}, new float[]{.15f, .22f, .12f, .51f}, rows);
    }

    private void medicationSection() {
        List<Map<String, Object>> meds = list(snap, "medications");
        w.heading("Medication and treatment summary", 30);
        if (meds.isEmpty()) {
            w.paragraph("No medicines were ordered during the stay.");
            return;
        }
        w.text("Administration figures come from the nursing records: a dose is shown as given only when a nurse recorded it.",
                false, 8f, PdfWriter.MUTED, 0);
        w.space(3);
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> m : meds) {
            String order = join(" | ", str(m, "dose"), str(m, "route"), str(m, "frequency"),
                    Boolean.TRUE.equals(m.get("prn")) ? "as needed" : null,
                    Boolean.TRUE.equals(m.get("infusion")) ? "infusion" + (str(m, "infusionRate") == null ? "" : " " + str(m, "infusionRate")) : null);
            String period = join(" - ", d(str(m, "startAt")), str(m, "stopAt") == null ? null : d(str(m, "stopAt")));
            String status = human(str(m, "orderStatus")) + (str(m, "orderStatusReason") == null ? "" : ": " + str(m, "orderStatusReason"));
            long given = n(m.get("given")), held = n(m.get("held")), refused = n(m.get("refused")), missed = n(m.get("missed"));
            String admin = given + held + refused + missed == 0 ? "No doses recorded"
                    : join(" | ", given > 0 ? "Given " + given : null, held > 0 ? "Held " + held : null,
                    refused > 0 ? "Refused " + refused : null, missed > 0 ? "Missed " + missed : null);
            rows.add(new String[]{str(m, "medicine"), (order == null ? "" : order + "\n") + "Signed by " + nz(str(m, "signedBy")),
                    period == null ? "-" : period, status, admin});
        }
        w.table(new String[]{"Medicine", "Order", "Period", "Order status", "Recorded administration"},
                new float[]{.22f, .27f, .15f, .16f, .20f}, rows);
    }

    private void infusionSection() {
        List<Map<String, Object>> rows = list(snap, "infusions");
        if (rows.isEmpty()) {
            return;
        }
        w.heading("IV infusions", 30);
        List<String[]> t = new ArrayList<>();
        for (Map<String, Object> f : rows) {
            t.add(new String[]{str(f, "medicine"), join(" | ", str(f, "orderedRate"), str(f, "orderedVolume")),
                    dt(str(f, "startedAt")) + "\nby " + nz(str(f, "startedBy")), str(f, "endedAt") == null ? "-" : dt(str(f, "endedAt")),
                    human(str(f, "status")) + (str(f, "endReason") == null ? "" : ": " + str(f, "endReason"))});
        }
        w.table(new String[]{"Infusion", "Ordered rate / volume", "Started", "Ended", "Status"}, new float[]{.24f, .2f, .2f, .14f, .22f}, t);
    }

    private void nursingSection() {
        Map<String, Object> counts = map(map(snap, "nursing"), "counts");
        w.heading("Nursing care summary", 20);
        if (counts.isEmpty()) {
            w.paragraph("No nursing records.");
            return;
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((k, v) -> parts.add(human(k) + ": " + v));
        w.paragraph("Nursing records during the stay - " + String.join(", ", parts)
                + ". The full nursing record and medication administration record are kept in the hospital's records.");
    }

    private void wardSection() {
        List<Map<String, Object>> wards = list(snap, "wardHistory");
        if (wards.size() < 2) {
            return; // one ward: nothing to add to the admission details
        }
        w.heading("Ward history", 30);
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> x : wards) {
            rows.add(new String[]{str(x, "ward"), dt(str(x, "from")), str(x, "until") == null ? "-" : dt(str(x, "until"))});
        }
        w.table(new String[]{"Ward", "From", "Until"}, new float[]{.5f, .25f, .25f}, rows);
    }

    @SuppressWarnings("unchecked")
    private void dischargeMedicines() {
        w.heading("Discharge medicines", 30);
        Object v = input.get("dischargeMedications");
        List<Map<String, Object>> meds = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m) {
                    meds.add((Map<String, Object>) m);
                }
            }
        }
        if (meds.isEmpty()) {
            w.paragraph(Boolean.TRUE.equals(input.get("noDischargeMedications")) ? "No medicines to continue after discharge." : "Not recorded.");
            return;
        }
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> m : meds) {
            rows.add(new String[]{str(m, "medicine"), str(m, "dose"), str(m, "route"), str(m, "frequency"), str(m, "duration"), str(m, "instructions")});
        }
        w.table(new String[]{"Medicine", "Dose", "Route", "Frequency", "Duration", "Instructions"},
                new float[]{.25f, .13f, .1f, .16f, .12f, .24f}, rows);
    }

    // ================================================================== shared

    private void patientBlock(boolean opd) {
        Map<String, Object> p = map(snap, "patient");
        String age = p.get("ageYears") == null ? null : p.get("ageYears") + " y";
        String ref = opd ? str(map(snap, "visit"), "encounterNumber") : str(map(snap, "admission"), "admissionNumber");
        w.keyValues(List.of(kv("Patient", str(p, "name")), kv("UHID", str(p, "uhid")), kv("MRN", str(p, "mrn")),
                kv("Age / sex", join(" / ", age, human(str(p, "gender")))), kv("Date of birth", d(str(p, "dateOfBirth"))),
                kv(opd ? "Encounter" : "Admission", ref)), 3);
    }

    private void diagnosisSection(String title, List<Map<String, Object>> rows, String empty) {
        w.heading(title, 24);
        if (rows.isEmpty()) {
            w.paragraph(empty == null ? "No diagnosis recorded." : empty);
            return;
        }
        diagnosisTable(rows);
    }

    private void diagnosisTable(List<Map<String, Object>> rows) {
        List<String[]> t = new ArrayList<>();
        for (Map<String, Object> d : rows) {
            t.add(new String[]{human(str(d, "type")) + (Boolean.TRUE.equals(d.get("primary")) ? " (primary)" : ""), str(d, "code"),
                    str(d, "description")});
        }
        w.table(new String[]{"Type", "ICD-10", "Diagnosis"}, new float[]{.2f, .14f, .66f}, t);
    }

    private void prescriptionSection() {
        List<Map<String, Object>> rx = list(snap, "prescriptions");
        w.heading("Prescription", 30);
        if (rx.isEmpty()) {
            w.paragraph("No medicines prescribed at this visit.");
            return;
        }
        for (Map<String, Object> r : rx) {
            w.text(nz(str(r, "prescriptionNumber")) + " - prescribed by " + nz(str(r, "prescriberName")) + " on " + dt(str(r, "issuedAt")),
                    false, 8f, PdfWriter.MUTED, 0);
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> i : list(r, "items")) {
                rows.add(new String[]{str(i, "medicine") + (Boolean.TRUE.equals(i.get("discontinued")) ? " (stopped)" : ""), str(i, "dose"),
                        str(i, "route"), str(i, "frequency"), i.get("durationDays") == null ? null : i.get("durationDays") + " day(s)",
                        str(i, "instructions")});
            }
            w.table(new String[]{"Medicine", "Dose", "Route", "Frequency", "Duration", "Instructions"},
                    new float[]{.27f, .13f, .1f, .16f, .11f, .23f}, rows);
        }
    }

    private void investigationSections(boolean opd) {
        List<Map<String, Object>> lab = list(snap, "lab");
        w.heading(opd ? "Investigations" : "Laboratory investigations", 30);
        if (lab.isEmpty() && (!opd || list(snap, "radiology").isEmpty())) {
            w.paragraph(opd && !list(snap, "pending").isEmpty() ? "No released results yet." : "No laboratory results.");
        }
        for (Map<String, Object> o : lab) {
            w.subheading(nz(str(o, "testName")) + (Boolean.TRUE.equals(o.get("critical")) ? "  (critical result)" : ""));
            w.text("Verified " + dt(str(o, "verifiedAt")) + (str(o, "verifiedBy") == null ? "" : " by " + str(o, "verifiedBy")), false, 8f, PdfWriter.MUTED, 0);
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> r : list(o, "results")) {
                rows.add(new String[]{str(r, "parameter"), join(" ", str(r, "value"), str(r, "unit")), str(r, "referenceRange"),
                        flag(str(r, "flag"))});
            }
            if (!rows.isEmpty()) {
                w.table(new String[]{"Parameter", "Result", "Reference range", "Flag"}, new float[]{.38f, .22f, .26f, .14f}, rows);
            }
        }
        List<Map<String, Object>> rad = list(snap, "radiology");
        if (!opd) {
            w.heading("Radiology investigations", 30);
            if (rad.isEmpty()) {
                w.paragraph("No radiology reports.");
            }
        }
        for (Map<String, Object> o : rad) {
            w.subheading(nz(str(o, "examination")) + (str(o, "modality") == null ? "" : " (" + str(o, "modality") + ")"));
            w.text("Verified " + dt(str(o, "verifiedAt")) + (str(o, "verifiedBy") == null ? "" : " by " + str(o, "verifiedBy")), false, 8f, PdfWriter.MUTED, 0);
            if (str(o, "impression") != null) {
                w.text("Impression: " + str(o, "impression"), false, 9.2f, PdfWriter.INK, 0);
            }
            if (str(o, "findings") != null) {
                w.text("Findings: " + str(o, "findings"), false, 8.6f, PdfWriter.INK, 0);
            }
            w.space(3);
        }
        List<Map<String, Object>> pending = list(snap, "pending");
        if (opd && !pending.isEmpty()) {
            w.subheading("Pending");
            pendingTable(pending);
        }
    }

    private void pendingTable(List<Map<String, Object>> pending) {
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> x : pending) {
            rows.add(new String[]{str(x, "kind"), str(x, "name"), dt(str(x, "orderedAt")), human(str(x, "status"))});
        }
        w.table(new String[]{"Type", "Investigation", "Ordered", "Status"}, new float[]{.16f, .44f, .2f, .2f}, rows);
    }

    private void proceduresBody() {
        List<Map<String, Object>> done = list(snap, "procedures");
        if (done.isEmpty()) {
            w.paragraph("No procedures performed.");
            return;
        }
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> pr : done) {
            rows.add(new String[]{str(pr, "name"), dt(str(pr, "performedAt")) + (str(pr, "performedBy") == null ? "" : "\nby " + str(pr, "performedBy")),
                    str(pr, "interpretation") != null ? str(pr, "interpretation") : "Report not yet verified"});
        }
        w.table(new String[]{"Procedure", "Performed", "Outcome / interpretation"}, new float[]{.28f, .22f, .5f}, rows);
    }

    private void vitalsTable(List<Map<String, Object>> rows, String empty) {
        if (rows.isEmpty()) {
            w.paragraph(empty);
            return;
        }
        List<String[]> t = new ArrayList<>();
        for (Map<String, Object> v : rows) {
            t.add(new String[]{dt(str(v, "at")), str(v, "text")});
        }
        w.table(new String[]{"Recorded", "Readings"}, new float[]{.22f, .78f}, t);
    }

    private void authorisation(boolean draft) {
        w.heading("Authorisation", 70);
        Map<String, Object> sig = meta.signature() == null ? Map.of() : meta.signature();
        if (draft) {
            w.notice("DRAFT - this document has not been reviewed and signed by a doctor. It is not valid for clinical use.");
        } else {
            String reg = str(sig, "registrationNumber") == null ? "Registration not recorded in the staff profile"
                    : "Registration " + join(", ", str(sig, "registrationNumber"), str(sig, "registrationCouncil"))
                    + (Boolean.TRUE.equals(sig.get("registrationVerified")) ? "" : " (not verified by the hospital)");
            w.keyValues(List.of(kv("Doctor", Objects.requireNonNullElse(str(sig, "displayName"), meta.finalizedByName())),
                    kv("Specialty", str(sig, "specialty")), kv("Professional registration", reg),
                    kv("Finalized", dt(meta.finalizedAt() == null ? null : meta.finalizedAt().toString()))), 2);
            w.text("Electronically finalized in MOMS by the doctor named above. No handwritten signature is reproduced.",
                    false, 8f, PdfWriter.MUTED, 0);
        }
        if (meta.amendmentReason() != null) {
            w.text("Amendment of an earlier version. Reason: " + meta.amendmentReason(), false, 8.4f, PdfWriter.INK, 0);
        }
        w.space(6);
        w.keyValues(List.of(kv("Report ID", meta.summaryId()), kv("Report number", meta.summaryNumber()),
                kv("Version", String.valueOf(meta.version())),
                kv("Generated", dt(meta.generatedAt() == null ? null : meta.generatedAt().toString())),
                kv("Source", SummaryAssembler.OPD.equals(str(snap, "summaryType"))
                        ? "Encounter " + nz(str(map(snap, "visit"), "encounterNumber"))
                        : "Admission " + nz(str(map(snap, "admission"), "admissionNumber"))),
                kv("Status", human(meta.status()))), 3);
    }

    /** Phase 25: all conditions treated during the admission, primary first, with their status at discharge. */
    private void problemSection() {
        List<Map<String, Object>> problems = list(snap, "problems");
        if (problems.isEmpty()) {
            return;
        }
        w.heading("Problems treated during this admission", 30);
        List<String[]> rows = new java.util.ArrayList<>();
        for (Map<String, Object> p : problems) {
            rows.add(new String[]{nz(str(p, "description")) + (str(p, "code") == null ? "" : " (" + str(p, "code") + ")"),
                    human(str(p, "classification")), human(str(p, "certainty")), human(str(p, "status")),
                    nz(str(p, "responsibleDepartmentName")), nz(str(p, "recordedByName"))});
        }
        w.table(new String[]{"Condition", "Type", "Certainty", "Status at discharge", "Responsible specialty", "Recorded by"},
                new float[]{0.30f, 0.10f, 0.12f, 0.14f, 0.17f, 0.17f}, rows);
    }

    /** Phase 25: each specialist's findings and recommendations; requests still open are listed, never hidden. */
    private void consultationSection() {
        List<Map<String, Object>> cs = list(snap, "consultations");
        if (cs.isEmpty()) {
            return;
        }
        w.heading("Specialist consultations", 30);
        List<String> open = new java.util.ArrayList<>();
        for (Map<String, Object> c : cs) {
            String who = nz(str(c, "department")) + (str(c, "doctorName") == null ? "" : " - " + str(c, "doctorName"));
            if (!"COMPLETED".equals(str(c, "status"))) {
                open.add(who + ": " + human(str(c, "status")) + (str(c, "closedReason") == null ? "" : " (" + str(c, "closedReason") + ")")
                        + " - requested for " + nz(str(c, "reason")));
                continue;
            }
            w.subheading(who + (str(c, "completedAt") == null ? "" : ", " + dt(str(c, "completedAt"))));
            w.keyValues(List.of(kv("Requested by", str(c, "requestedBy")), kv("Question", str(c, "reason")),
                    kv("For problem", str(c, "relatedProblem"))), 3);
            text("Findings", str(c, "findings"));
            if (str(c, "assessment") != null) {
                text("Assessment", str(c, "assessment"));
            }
            text("Recommendations", str(c, "recommendations"));
            if (str(c, "followUpInstructions") != null) {
                text("Specialist follow-up", str(c, "followUpInstructions"));
            }
        }
        if (!open.isEmpty()) {
            w.subheading("Consultations not completed during the admission");
            w.bullets(open);
        }
    }

    // ------------------------------------------------------------------ helpers

    private void text(String title, String body) {
        w.heading(title, 20);
        para(body, "Not recorded.");
    }

    private void para(String body, String empty) {
        w.paragraph(body == null ? empty : body);
    }

    private static String[] kv(String k, String v) {
        return new String[]{k, v};
    }

    private String dt(String iso) {
        Instant i = SummaryAssembler.instant(iso);
        return i == null ? "-" : DT.format(i.atZone(zone));
    }

    private String d(String value) {
        if (value == null) {
            return "-";
        }
        try {
            return D.format(LocalDate.parse(value.length() > 10 ? value.substring(0, 10) : value));
        } catch (Exception e) {
            Instant i = SummaryAssembler.instant(value);
            return i == null ? value : D.format(i.atZone(zone));
        }
    }

    private static String flag(String f) {
        return f == null || "NORMAL".equals(f) ? "" : human(f);
    }

    static String human(String v) {
        if (v == null || v.isBlank()) {
            return "-";
        }
        String s = v.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static long n(Object o) {
        return o instanceof Number x ? x.longValue() : 0L;
    }

    private static String nz(String s) {
        return s == null ? "-" : s;
    }

    private static String join(String sep, String... parts) {
        String s = String.join(sep, java.util.Arrays.stream(parts).filter(p -> p != null && !p.isBlank()).toList());
        return s.isBlank() ? null : s;
    }
}

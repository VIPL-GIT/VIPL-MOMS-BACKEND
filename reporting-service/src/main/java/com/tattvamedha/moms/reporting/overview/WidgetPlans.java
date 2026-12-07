package com.tattvamedha.moms.reporting.overview;

import static com.tattvamedha.moms.reporting.overview.WidgetData.alert;
import static com.tattvamedha.moms.reporting.overview.WidgetData.item;
import static com.tattvamedha.moms.reporting.overview.WidgetData.items;
import static com.tattvamedha.moms.reporting.overview.WidgetData.kpi;
import static com.tattvamedha.moms.reporting.overview.WidgetData.label;
import static com.tattvamedha.moms.reporting.overview.WidgetData.num;
import static com.tattvamedha.moms.reporting.overview.WidgetData.row;
import static com.tattvamedha.moms.reporting.overview.WidgetData.str;
import static com.tattvamedha.moms.reporting.overview.WidgetData.worklist;

import com.tattvamedha.moms.reporting.overview.DashboardModels.WidgetType;
import com.tattvamedha.moms.reporting.overview.DelegatedClient.Caller;
import com.tattvamedha.moms.reporting.overview.StatsSource.Source;
import com.tattvamedha.moms.reporting.overview.StatsSource.Stats;
import com.tattvamedha.moms.reporting.overview.Workspace.Perms;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The widgets of each workspace: what each shows, which permission it needs and where its data comes from.
 *
 * <p>Rules every widget follows:</p>
 * <ul>
 *   <li>It is planned only when the caller holds one of its permissions; the owning service checks again.</li>
 *   <li>Lists come from the module's own API called as the caller (see {@link DelegatedClient}); hospital-wide
 *       counts come from the owning service's statistics ({@link StatsSource}) for the validated hospital.</li>
 *   <li>Worklist previews carry at most {@link #PREVIEW} rows and only what is needed to pick the next task
 *       (name, UHID, test or doctor, status, time): no notes, diagnoses, contact details or dates of birth.</li>
 *   <li>Money comes from the owning service as decimals; nothing is added up across different kinds of amount.</li>
 * </ul>
 */
final class WidgetPlans {

    static final int PREVIEW = 6;
    /** Hospitals compared on the organisation dashboard (the largest organisations are summarised, not listed). */
    static final int MAX_COMPARED_HOSPITALS = 25;

    private WidgetPlans() {
    }

    /** Everything a plan may use; all of it resolved and validated on the server. */
    record Ctx(Caller caller, Perms perms, UUID tenantId, UUID hospitalId, UUID staffId, LocalDate date, LocalDate today,
               boolean analyticsIncluded, DelegatedClient api, StatsSource stats, Fanout fanout) {

        Object get(String service, String path, Map<String, ?> query) {
            return api.get(caller, service, path, query);
        }

        Stats stats(Source source) {
            return stats.get(tenantId, hospitalId, source, date, caller.calls());
        }
    }

    /** Runs independent sub-requests of one widget in parallel (organisation dashboards). */
    interface Fanout {
        <T> List<T> all(List<Supplier<T>> tasks);
    }

    record Spec(String id, WidgetType type, String title, String description, String viewAllKey, int order) {
    }

    /** Data per widget id; {@code staleAsOf} is set when the figures are the last known ones, not current ones. */
    record Loaded(Map<String, Map<String, Object>> data, Instant staleAsOf) {
        static Loaded of(Map<String, Map<String, Object>> data) {
            return new Loaded(data, null);
        }
    }

    interface Loader {
        Loaded load();
    }

    /** One source call (or a few) feeding one or more widgets. */
    record Plan(List<Spec> specs, Loader loader) {
    }

    /** A widget that does not apply, with the reason. */
    static final class NotApplicable extends RuntimeException {
        NotApplicable(String message) {
            super(message);
        }
    }

    static final class NotIncluded extends RuntimeException {
        NotIncluded(String message) {
            super(message);
        }
    }

    static List<Plan> plans(Workspace w, Ctx c) {
        List<Plan> out = new ArrayList<>();
        switch (w) {
            case PLATFORM -> platform(c, out);
            case ORGANISATION -> organisation(c, out);
            case DOCTOR -> doctor(c, out);
            case NURSING -> nursing(c, out);
            case HOSPITAL_OPERATIONS -> operations(c, out);
            case LABORATORY -> laboratory(c, out);
            case RADIOLOGY -> radiology(c, out);
            case PHARMACY -> pharmacy(c, out);
            case FRONT_DESK -> frontDesk(c, out);
            case BEDS -> beds(c, out);
            case BILLING -> billing(c, out);
            case FINANCE -> finance(c, out);
            default -> {
            }
        }
        return out;
    }

    private static Spec spec(String id, WidgetType type, String title, String description, String viewAll, int order) {
        return new Spec(id, type, title, description, viewAll, order);
    }

    private static Loaded one(String id, Map<String, Object> data) {
        Map<String, Map<String, Object>> m = new LinkedHashMap<>();
        m.put(id, data);
        return Loaded.of(m);
    }

    private static Map<String, Object> q(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] != null) {
                m.put((String) kv[i], kv[i + 1]);
            }
        }
        return m;
    }

    /** A widget fed by one hospital statistics source. */
    private static Plan statsPlan(Ctx c, Source source, List<Spec> specs,
                                  java.util.function.Function<Map<String, Object>, Map<String, Map<String, Object>>> map) {
        return new Plan(specs, () -> {
            Stats s = c.stats(source);
            return new Loaded(map.apply(s.values()), s.stale() ? s.asOf() : null);
        });
    }

    private static Map<String, Map<String, Object>> single(String id, Map<String, Object> data) {
        Map<String, Map<String, Object>> m = new LinkedHashMap<>();
        m.put(id, data);
        return m;
    }

    // =================================================================================================== platform

    private static void platform(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        if (p.has("tenant.read")) {
            out.add(new Plan(List.of(
                    spec("platform.tenants", WidgetType.KPI, "Organisations", "Healthcare organisations on the platform", "TENANTS", 10),
                    spec("platform.tenantStatus", WidgetType.BREAKDOWN, "Organisations by status", null, "TENANTS", 40)), () -> {
                Object page = c.get("tenant-service", "/api/v1/tenants", q("page", 0, "size", 200));
                List<Map<String, Object>> rows = DelegatedClient.rows(page);
                long total = DelegatedClient.total(page);
                Map<String, Long> byStatus = new LinkedHashMap<>();
                rows.forEach(r -> byStatus.merge(Objects.toString(r.get("status"), "UNKNOWN"), 1L, Long::sum));
                long active = byStatus.getOrDefault("ACTIVE", 0L);
                Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                m.put("platform.tenants", kpi(total, null, active + " active"));
                List<Map<String, Object>> its = new ArrayList<>();
                byStatus.forEach((k, v) -> its.add(item(k, label(k), v, null, "ACTIVE".equals(k) ? "success" : null)));
                Map<String, Object> breakdown = items(its);
                if (total > rows.size()) {
                    breakdown.put("note", "Counted from the first " + rows.size() + " organisations");
                }
                m.put("platform.tenantStatus", breakdown);
                return Loaded.of(m);
            }));
        }
        if (p.has("hospital.read")) {
            out.add(new Plan(List.of(spec("platform.hospitals", WidgetType.KPI, "Hospitals", "Registered hospitals across all organisations",
                    "HOSPITALS", 20)), () -> one("platform.hospitals",
                    kpi(DelegatedClient.total(c.get("hospital-service", "/api/v1/hospitals", q("page", 0, "size", 1))), null, null))));
        }
        if (p.any("platform.user.read", "auth.user.view")) {
            out.add(new Plan(List.of(spec("platform.users", WidgetType.KPI, "Accounts", "Sign-in accounts you can manage",
                    "PLATFORM_USERS", 30)), () -> one("platform.users",
                    kpi(DelegatedClient.total(c.get("auth-service", "/api/v1/admin/users", q("page", 0, "size", 1))), null, null))));
        }
        if (p.has("licensing.read")) {
            out.add(new Plan(List.of(
                    spec("platform.licenses", WidgetType.KPI, "Hospital licences in use", "Allocated of purchased, across subscriptions", "LICENSING", 25),
                    spec("platform.subscriptions", WidgetType.TABLE, "Licence usage by organisation", "From the organisations' subscriptions", "LICENSING", 50)), () -> {
                Object page = c.get("tenant-service", "/api/v1/licensing/subscriptions", q("page", 0, "size", 50, "sort", "organisation"));
                List<Map<String, Object>> rows = DelegatedClient.rows(page);
                long purchased = 0;
                long allocated = 0;
                List<Map<String, Object>> tableRows = new ArrayList<>();
                for (Map<String, Object> r : rows) {
                    purchased += num(r.get("purchased"));
                    allocated += num(r.get("allocated"));
                    tableRows.add(WidgetData.tableRow(str(r.get("id")), q(
                            "organisation", str(r.get("organisation")), "plan", str(r.get("planName")),
                            "status", label(str(r.get("status"))), "purchased", r.get("purchased"),
                            "allocated", r.get("allocated"), "available", r.get("available"), "endsOn", r.get("endsOn"))));
                }
                Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                m.put("platform.licenses", kpi(allocated, null, "of " + purchased + " purchased"));
                m.put("platform.subscriptions", WidgetData.table(List.of(
                        WidgetData.column("organisation", "Organisation", null), WidgetData.column("plan", "Plan", null),
                        WidgetData.column("status", "Status", null), WidgetData.column("purchased", "Purchased", null),
                        WidgetData.column("allocated", "In use", null), WidgetData.column("available", "Free", null),
                        WidgetData.column("endsOn", "Ends on", "date")), tableRows, DelegatedClient.total(page) > rows.size()));
                return Loaded.of(m);
            }));
        }
    }

    // =================================================================================================== organisation

    private static void organisation(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        if (!p.has("hospital.read")) {
            return;
        }
        boolean ops = p.has("reports.dashboard.read");
        boolean money = p.any("finance.read", "billing.report.read");
        List<Spec> specs = new ArrayList<>(List.of(
                spec("org.hospitals", WidgetType.KPI, "Hospitals", "Hospitals of your organisation", "HOSPITALS", 10)));
        if (ops) {
            specs.add(spec("org.appointments", WidgetType.KPI, "Appointments today", "Across active hospitals; cancelled and unpaid holds excluded", null, 20));
            specs.add(spec("org.inpatients", WidgetType.KPI, "Inpatients now", "Admitted or with discharge started", null, 30));
            specs.add(spec("org.beds", WidgetType.KPI, "Beds ready", "Clean, not blocked and free for a new admission", null, 40));
            if (money) {
                specs.add(spec("org.collected", WidgetType.KPI, "Collected today", "Payments received (advance deposits excluded)", "BILLING_REPORTS", 50));
            }
            specs.add(spec("org.compare", WidgetType.TABLE, "Hospitals today", "Live figures per hospital", "HOSPITALS", 60));
        } else {
            specs.add(spec("org.list", WidgetType.TABLE, "Hospitals", null, "HOSPITALS", 60));
        }
        out.add(new Plan(specs, () -> {
            Object page = c.get("hospital-service", "/api/v1/hospitals", q("page", 0, "size", 100, "sort", "hospitalName"));
            List<Map<String, Object>> hospitals = DelegatedClient.rows(page);
            long total = DelegatedClient.total(page);
            List<Map<String, Object>> active = hospitals.stream().filter(h -> "ACTIVE".equals(h.get("status"))).toList();
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("org.hospitals", kpi(total, null, active.size() + " active"));
            if (!ops) {
                List<Map<String, Object>> rows = hospitals.stream().map(h -> WidgetData.tableRow(str(h.get("id")), q(
                        "name", str(h.get("hospitalName")), "code", str(h.get("hospitalCode")), "status", label(str(h.get("status"))))))
                        .toList();
                m.put("org.list", WidgetData.table(List.of(WidgetData.column("name", "Hospital", null),
                        WidgetData.column("code", "Code", null), WidgetData.column("status", "Status", null)), rows, total > hospitals.size()));
                return Loaded.of(m);
            }
            if (!c.analyticsIncluded()) {
                throw new NotIncluded("Organisation analytics is not included in your organisation's subscription.");
            }
            List<Map<String, Object>> compared = active.stream().limit(MAX_COMPARED_HOSPITALS).toList();
            List<Supplier<Map<String, Object>>> tasks = new ArrayList<>();
            for (Map<String, Object> h : compared) {
                UUID hid = UUID.fromString(str(h.get("id")));
                tasks.add(() -> hospitalFigures(c, hid, money));
            }
            List<Map<String, Object>> figures = c.fanout().all(tasks);
            BigDecimal appointments = BigDecimal.ZERO;
            BigDecimal inpatients = BigDecimal.ZERO;
            BigDecimal ready = BigDecimal.ZERO;
            BigDecimal collected = BigDecimal.ZERO;
            int missing = 0;
            Instant stale = null;
            List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = 0; i < compared.size(); i++) {
                Map<String, Object> h = compared.get(i);
                Map<String, Object> f = figures.get(i);
                if (f == null) {
                    missing++;
                    rows.add(WidgetData.tableRow(str(h.get("id")), q("name", str(h.get("hospitalName")), "unavailable", true)));
                    continue;
                }
                if (f.get("staleAsOf") instanceof Instant at) {
                    stale = stale == null || at.isBefore(stale) ? at : stale;
                }
                appointments = appointments.add(WidgetData.dec(f.get("appointments")));
                inpatients = inpatients.add(WidgetData.dec(f.get("inpatients")));
                ready = ready.add(WidgetData.dec(f.get("bedsReady")));
                collected = collected.add(WidgetData.dec(f.get("collected")));
                Map<String, Object> cells = q("name", str(h.get("hospitalName")), "appointments", f.get("appointments"),
                        "completed", f.get("completed"), "inpatients", f.get("inpatients"), "occupied", f.get("occupiedBeds"),
                        "totalBeds", f.get("totalBeds"), "ready", f.get("bedsReady"));
                if (money) {
                    cells.put("collected", f.get("collected"));
                }
                rows.add(WidgetData.tableRow(str(h.get("id")), cells));
            }
            String partialNote = missing == 0 ? null : missing + " of " + compared.size() + " hospitals did not answer; totals leave them out.";
            m.put("org.appointments", kpi(appointments, null, partialNote));
            m.put("org.inpatients", kpi(inpatients, null, partialNote));
            m.put("org.beds", kpi(ready, null, partialNote));
            if (money) {
                m.put("org.collected", kpi(collected, "INR", partialNote));
            }
            List<Map<String, Object>> columns = new ArrayList<>(List.of(
                    WidgetData.column("name", "Hospital", null), WidgetData.column("appointments", "Appointments", null),
                    WidgetData.column("completed", "Completed", null), WidgetData.column("inpatients", "Inpatients", null),
                    WidgetData.column("occupied", "Beds occupied", null), WidgetData.column("totalBeds", "Beds", null),
                    WidgetData.column("ready", "Beds ready", null)));
            if (money) {
                columns.add(WidgetData.column("collected", "Collected", "INR"));
            }
            Map<String, Object> table = WidgetData.table(columns, rows, active.size() > compared.size());
            if (partialNote != null) {
                table.put("note", partialNote);
            }
            m.put("org.compare", table);
            return new Loaded(m, stale);
        }));
    }

    /** OPD, beds and (when permitted) collections of one hospital, or null when its sources did not answer. */
    private static Map<String, Object> hospitalFigures(Ctx c, UUID hospitalId, boolean money) {
        try {
            Stats opd = c.stats().get(c.tenantId(), hospitalId, Source.OPD, c.date(), c.caller().calls());
            Stats ipd = c.stats().get(c.tenantId(), hospitalId, Source.IPD, c.date(), c.caller().calls());
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("appointments", activeAppointments(opd.values()));
            f.put("completed", opd.values().get("completedToday"));
            f.put("inpatients", ipd.values().get("activeAdmissions"));
            f.put("occupiedBeds", ipd.values().get("occupiedBeds"));
            f.put("totalBeds", ipd.values().get("totalBeds"));
            f.put("bedsReady", ipd.values().get("bedsReady"));
            Instant stale = opd.stale() ? opd.asOf() : null;
            if (ipd.stale() && (stale == null || ipd.asOf().isBefore(stale))) {
                stale = ipd.asOf();
            }
            if (money) {
                Stats fin = c.stats().get(c.tenantId(), hospitalId, Source.FINANCE, c.date(), c.caller().calls());
                f.put("collected", fin.values().get("collectedToday"));
                if (fin.stale() && (stale == null || fin.asOf().isBefore(stale))) {
                    stale = fin.asOf();
                }
            }
            if (stale != null) {
                f.put("staleAsOf", stale);
            }
            return f;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Appointments of the day that are going ahead or took place: all minus cancelled and unpaid online holds. */
    static BigDecimal activeAppointments(Map<String, Object> opd) {
        BigDecimal all = WidgetData.dec(opd.get("appointmentsToday"));
        return all.subtract(WidgetData.dec(opd.get("cancelledToday"))).subtract(WidgetData.dec(opd.get("pendingPaymentToday"))).max(BigDecimal.ZERO);
    }

    // =================================================================================================== doctor

    private static void doctor(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        String staff = c.staffId() == null ? null : c.staffId().toString();
        if (p.any("appointment.read", "appointment.consult")) {
            out.add(new Plan(List.of(
                    spec("doctor.waiting", WidgetType.WORKLIST, "Waiting for me", "Checked in for you today, by token", "MY_OPD_QUEUE", 10),
                    spec("doctor.today", WidgetType.BREAKDOWN, "My appointments today", "By status; unpaid online holds not shown", "MY_OPD_QUEUE", 40)), () -> {
                requireStaff(staff);
                Object page = c.get("appointment-service", "/api/v1/appointments/appointments",
                        q("date", c.today(), "doctorId", staff, "page", 0, "size", 200));
                List<Map<String, Object>> rows = DelegatedClient.rows(page);
                Map<String, Long> by = new LinkedHashMap<>();
                rows.forEach(r -> by.merge(str(r.get("status")), 1L, Long::sum));
                List<Map<String, Object>> waiting = rows.stream()
                        .filter(r -> "CHECKED_IN".equals(r.get("status")) || "IN_CONSULTATION".equals(r.get("status")))
                        .sorted(Comparator.comparing((Map<String, Object> r) -> num(r.get("tokenNumber")) == 0 ? Long.MAX_VALUE : num(r.get("tokenNumber"))))
                        .toList();
                Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                m.put("doctor.waiting", worklist(waiting.size(), waiting.stream().limit(PREVIEW).map(r -> row(str(r.get("id")),
                        str(r.get("patientName")), r.get("tokenNumber") == null ? null : "Token " + r.get("tokenNumber"),
                        str(r.get("patientUhid")), label(str(r.get("status"))),
                        "IN_CONSULTATION".equals(r.get("status")) ? "info" : null, str(r.get("startTime")))).toList()));
                Map<String, Object> breakdown = items(List.of(
                        item("BOOKED", "Booked, not arrived", by.getOrDefault("BOOKED", 0L), null, null),
                        item("CHECKED_IN", "Waiting", by.getOrDefault("CHECKED_IN", 0L), null, "info"),
                        item("IN_CONSULTATION", "In consultation", by.getOrDefault("IN_CONSULTATION", 0L), null, null),
                        item("COMPLETED", "Completed", by.getOrDefault("COMPLETED", 0L), null, "success"),
                        item("NO_SHOW", "No-show", by.getOrDefault("NO_SHOW", 0L), null, null),
                        item("CANCELLED", "Cancelled", by.getOrDefault("CANCELLED", 0L), null, null)));
                if (DelegatedClient.total(page) > rows.size()) {
                    breakdown.put("note", "Counted from the first " + rows.size() + " appointments");
                }
                m.put("doctor.today", breakdown);
                return Loaded.of(m);
            }));
        }
        if (p.any("admission.read", "treatment.encounter.manage")) {
            out.add(new Plan(List.of(spec("doctor.inpatients", WidgetType.WORKLIST, "My inpatients", "Admitted under you or on your care team",
                    "MY_INPATIENTS", 20)), () -> {
                Object page = c.get("admission-service", "/api/v1/admissions/admissions",
                        q("status", "ADMITTED", "mine", true, "page", 0, "size", PREVIEW));
                return one("doctor.inpatients", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> row(
                        str(r.get("id")), str(r.get("patientName")), str(r.get("admissionNumber")),
                        WidgetData.joined(" · ", str(r.get("patientUhid")), str(r.get("wardName")),
                                r.get("currentBedNumber") == null ? null : "Bed " + r.get("currentBedNumber")),
                        null, null, str(r.get("admittedAt")))).toList()));
            }));
        }
        if (p.has("treatment.encounter.manage")) {
            out.add(new Plan(List.of(spec("doctor.roundsToConfirm", WidgetType.KPI, "Rounds to confirm",
                    "Ward rounds written down for you by ward staff", "MY_INPATIENTS", 30)), () -> one("doctor.roundsToConfirm",
                    kpi(DelegatedClient.total(c.get("admission-service", "/api/v1/admissions/admissions/rounds/awaiting-my-confirmation", null)), null, null))));
        }
        if (p.any("treatment.read", "treatment.medication.administer")) {
            out.add(new Plan(List.of(spec("doctor.consultations", WidgetType.WORKLIST, "Consultation requests",
                    "Open requests sent to you or your department", "CONSULTATIONS", 15)), () -> {
                List<Map<String, Object>> rows = DelegatedClient.rows(c.get("treatment-service", "/api/v1/treatments/consultations",
                        q("box", "MINE", "openOnly", true)));
                long urgent = rows.stream().filter(r -> !"ROUTINE".equals(r.get("priority")) && r.get("priority") != null).count();
                long overdue = rows.stream().filter(r -> Boolean.TRUE.equals(r.get("overdue"))).count();
                Map<String, Object> data = worklist(rows.size(), rows.stream()
                        .sorted(Comparator.comparing((Map<String, Object> r) -> Boolean.TRUE.equals(r.get("overdue")) ? 0 : 1)
                                .thenComparing(r -> "ROUTINE".equals(r.get("priority")) ? 1 : 0))
                        .limit(PREVIEW).map(r -> row(str(r.get("id")), str(r.get("patientName")),
                                "From " + Objects.requireNonNullElse(str(r.get("requestingDoctorName")), Objects.requireNonNullElse(str(r.get("requestingDepartmentName")), "a colleague")),
                                WidgetData.joined(" · ", str(r.get("wardName")), r.get("bedNumber") == null ? null : "Bed " + r.get("bedNumber"),
                                        r.get("priority") == null ? null : label(str(r.get("priority")))),
                                label(str(r.get("status"))), Boolean.TRUE.equals(r.get("overdue")) ? "danger"
                                        : "ROUTINE".equals(r.get("priority")) ? null : "warning", str(r.get("requestedAt")))).toList());
                data.put("urgent", urgent);
                data.put("overdue", overdue);
                return one("doctor.consultations", data);
            }));
            out.add(new Plan(List.of(spec("doctor.openEncounters", WidgetType.KPI, "Open consultations",
                    "Encounters you started and have not completed", "OPEN_ENCOUNTERS", 35)), () -> {
                requireStaff(staff);
                return one("doctor.openEncounters", kpi(DelegatedClient.total(c.get("treatment-service", "/api/v1/treatments/encounters",
                        q("doctorId", staff, "status", "IN_PROGRESS", "page", 0, "size", 1))), null, null));
            }));
        }
        if (p.has("clinical.summary.draft")) {
            out.add(new Plan(List.of(spec("doctor.summaryDrafts", WidgetType.KPI, "Summary drafts",
                    "Visit and discharge summaries not yet finalized", "SUMMARY_DRAFTS", 45)), () -> one("doctor.summaryDrafts",
                    kpi(DelegatedClient.total(c.get("records-service", "/api/v1/records/summaries", q("status", "DRAFT", "page", 0, "size", 1))), null, null))));
        }
    }

    private static void requireStaff(String staff) {
        if (staff == null) {
            throw new NotApplicable("Your account is not linked to a staff record, so personal worklists cannot be shown.");
        }
    }

    // =================================================================================================== nursing

    private static void nursing(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        if (p.any("admission.nursing.manage", "treatment.medication.administer", "nursing.supervise")) {
            out.add(new Plan(List.of(
                    spec("nursing.patients", WidgetType.KPI, "Patients in my wards", "Wards you cover on this shift", "MY_WARD", 10),
                    spec("nursing.dueNow", WidgetType.KPI, "Doses due now", "Scheduled doses due within the administration window", "MY_WARD", 20),
                    spec("nursing.overdue", WidgetType.KPI, "Overdue doses", "Past their window and not yet recorded", "MY_WARD", 25),
                    spec("nursing.doses", WidgetType.BREAKDOWN, "Medication rounds", "Scheduled doses for the patients of your wards", "MY_WARD", 40),
                    spec("nursing.infusions", WidgetType.KPI, "Running infusions", null, "MY_WARD", 30)), () -> {
                Object body = c.get("treatment-service", "/api/v1/treatments/nursing/worklist", null);
                Map<String, Object> w = body instanceof Map<?, ?> mm ? WidgetData.map(mm) : Map.of();
                Map<String, Object> counts = w.get("counts") instanceof Map<?, ?> cm ? WidgetData.map(cm) : Map.of();
                boolean onDuty = Boolean.TRUE.equals(w.get("onDuty"));
                List<String> wards = w.get("wards") instanceof List<?> l ? l.stream().filter(x -> x instanceof Map<?, ?>)
                        .map(x -> str(((Map<?, ?>) x).get("name"))).filter(Objects::nonNull).toList() : List.of();
                int patients = w.get("patients") instanceof List<?> l ? l.size() : 0;
                Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                m.put("nursing.patients", kpi(patients, null, onDuty ? (wards.isEmpty() ? null : String.join(", ", wards))
                        : "You are not on a ward shift right now"));
                m.put("nursing.dueNow", kpi(num(counts.get("dueNow")), null, null));
                m.put("nursing.overdue", WidgetData.toned(kpi(num(counts.get("overdue")), null, null), num(counts.get("overdue")) > 0 ? "danger" : null));
                m.put("nursing.infusions", kpi(num(counts.get("activeInfusions")), null, null));
                m.put("nursing.doses", items(List.of(
                        item("dueNow", "Due now", num(counts.get("dueNow")), null, "info"),
                        item("overdue", "Overdue", num(counts.get("overdue")), null, "danger"),
                        item("inProgress", "Being given", num(counts.get("inProgress")), null, null),
                        item("upcoming", "Later this shift", num(counts.get("upcoming")), null, null),
                        item("completed", "Given", num(counts.get("completed")), null, "success"),
                        item("held", "Held, refused or missed", num(counts.get("held")), null, "warning"),
                        item("attention", "Need attention", num(counts.get("attention")), null, "warning"))));
                return Loaded.of(m);
            }));
        }
        if (p.any("admission.nursing.manage", "nursing.supervise", "nursing.coverage.manage")) {
            out.add(new Plan(List.of(spec("nursing.handovers", WidgetType.WORKLIST, "Handovers to acknowledge",
                    "Shift handovers of your wards in the last day", "HANDOVERS", 50)), () -> {
                List<Map<String, Object>> rows = DelegatedClient.rows(c.get("admission-service", "/api/v1/admissions/nursing/handovers", q("days", 1)));
                List<Map<String, Object>> waiting = rows.stream().filter(r -> "SUBMITTED".equals(r.get("status"))).toList();
                return one("nursing.handovers", worklist(waiting.size(), waiting.stream().limit(PREVIEW).map(r -> row(str(r.get("id")),
                        str(r.get("wardName")), WidgetData.joined(" · ", str(r.get("shiftName")), str(r.get("handedOverByName"))),
                        r.get("patientsCount") == null ? null : r.get("patientsCount") + " patients", "Waiting", "warning",
                        str(r.get("handedOverAt")))).toList()));
            }));
        }
        if (p.any("nursing.supervise", "nursing.coverage.manage")) {
            out.add(new Plan(List.of(
                    spec("nursing.wards", WidgetType.TABLE, "Wards now", "Patients, cover and medication work per ward", "STAFFING", 60),
                    spec("nursing.alerts", WidgetType.ALERTS, "Staffing alerts", null, "STAFFING", 5)), () -> {
                Object body = c.get("admission-service", "/api/v1/admissions/nursing/staffing", null);
                Map<String, Object> s = body instanceof Map<?, ?> mm ? WidgetData.map(mm) : Map.of();
                List<Map<String, Object>> rows = new ArrayList<>();
                List<Map<String, Object>> alerts = new ArrayList<>();
                if (s.get("wards") instanceof List<?> wards) {
                    for (Object o : wards) {
                        if (!(o instanceof Map<?, ?> wm)) {
                            continue;
                        }
                        Map<String, Object> w = WidgetData.map(wm);
                        Map<String, Object> t = w.get("tasks") instanceof Map<?, ?> tm ? WidgetData.map(tm) : Map.of();
                        int onDuty = w.get("onDuty") instanceof List<?> l ? l.size() : 0;
                        rows.add(WidgetData.tableRow(str(w.get("wardId")), q("ward", str(w.get("wardName")), "inpatients", w.get("inpatients"),
                                "onDuty", onDuty, "cover", label(str(w.get("coverageStatus"))), "dueNow", t.get("dueNow"),
                                "overdue", t.get("overdue"), "handovers", w.get("handoversAwaitingAcknowledgement"))));
                        if (num(t.get("overdue")) > 0) {
                            alerts.add(alert("WARNING", str(w.get("wardName")) + ": " + num(t.get("overdue")) + " overdue doses", "STAFFING"));
                        }
                    }
                }
                if (s.get("warnings") instanceof List<?> warnings) {
                    warnings.forEach(x -> alerts.add(alert("WARNING", String.valueOf(x), "STAFFING")));
                }
                Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                m.put("nursing.wards", WidgetData.table(List.of(WidgetData.column("ward", "Ward", null),
                        WidgetData.column("inpatients", "Patients", null), WidgetData.column("onDuty", "Nurses on duty", null),
                        WidgetData.column("cover", "Cover", null), WidgetData.column("dueNow", "Doses due", null),
                        WidgetData.column("overdue", "Overdue", null), WidgetData.column("handovers", "Handovers waiting", null)), rows, false));
                m.put("nursing.alerts", WidgetData.alerts(alerts));
                return Loaded.of(m);
            }));
        }
    }

    // =================================================================================================== hospital operations

    private static void operations(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        if (p.has("reports.dashboard.read")) {
            if (!c.analyticsIncluded()) {
                out.add(new Plan(List.of(spec("ops.notIncluded", WidgetType.ALERTS, "Hospital operations", null, null, 1)), () -> {
                    throw new NotIncluded("Hospital analytics is not included in your organisation's subscription.");
                }));
            } else {
                out.add(statsPlan(c, Source.OPD, List.of(
                        spec("ops.appointments", WidgetType.KPI, "Appointments", "Of the day; cancelled and unpaid holds excluded", "APPOINTMENTS", 10),
                        spec("ops.opd", WidgetType.METRICS, "Outpatients", null, "APPOINTMENTS", 40)), v -> {
                    Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                    m.put("ops.appointments", kpi(activeAppointments(v), null, WidgetData.dec(v.get("completedToday")) + " completed"));
                    m.put("ops.opd", items(List.of(item("checkedIn", "Checked in or with the doctor", v.get("checkedInToday"), null, null),
                            item("completed", "Completed", v.get("completedToday"), null, "success"),
                            item("noShow", "No-shows", v.get("noShowToday"), null, null),
                            item("cancelled", "Cancelled", v.get("cancelledToday"), null, null))));
                    return m;
                }));
                out.add(statsPlan(c, Source.IPD, List.of(
                        spec("ops.inpatients", WidgetType.KPI, "Inpatients now", "Admitted or with discharge started", "ADMISSIONS", 20),
                        spec("ops.bedsReady", WidgetType.KPI, "Beds ready", "Clean, not blocked and free", "BED_BOARD", 30),
                        spec("ops.ipd", WidgetType.METRICS, "Inpatients and beds", null, "BED_BOARD", 45),
                        spec("ops.alerts", WidgetType.ALERTS, "Needs attention", null, null, 5)), v -> {
                    Map<String, Map<String, Object>> m = new LinkedHashMap<>();
                    m.put("ops.inpatients", kpi(v.get("activeAdmissions"), null, WidgetData.dec(v.get("admissionsToday")) + " admitted, " + WidgetData.dec(v.get("dischargesToday")) + " discharged"));
                    m.put("ops.bedsReady", kpi(v.get("bedsReady"), null, occupancyNote(v)));
                    m.put("ops.ipd", items(List.of(item("occupied", "Beds occupied", v.get("occupiedBeds"), null, null),
                            item("total", "Beds in service", v.get("totalBeds"), null, null),
                            item("cleaning", "Being cleaned", v.get("bedsCleaning"), null, null),
                            item("blocked", "Blocked or in maintenance", WidgetData.dec(v.get("bedsBlocked")).add(WidgetData.dec(v.get("bedsMaintenance"))), null, null),
                            item("admitted", "Admitted on this day", v.get("admissionsToday"), null, null),
                            item("discharged", "Discharged on this day", v.get("dischargesToday"), null, null),
                            item("emergency", "Open emergency visits", v.get("emergencyOpen"), null, null))));
                    m.put("ops.alerts", WidgetData.alerts(bedAlerts(v)));
                    return m;
                }));
                out.add(statsPlan(c, Source.CLINICAL, List.of(spec("ops.clinical", WidgetType.METRICS, "Clinical", null, null, 50)), v -> single("ops.clinical",
                        items(List.of(item("open", "Open encounters", v.get("openEncounters"), null, null),
                                item("completed", "Consultations completed", v.get("encountersCompletedToday"), null, "success"),
                                item("rx", "Prescriptions written", v.get("prescriptionsToday"), null, null),
                                item("surgeries", "Surgeries scheduled", v.get("surgeriesScheduledToday"), null, null))))));
                out.add(statsPlan(c, Source.LABORATORY, List.of(spec("ops.lab", WidgetType.METRICS, "Laboratory", null, "LAB_WORKLIST", 55)), v -> single("ops.lab",
                        labItems(v))));
                out.add(statsPlan(c, Source.RADIOLOGY, List.of(spec("ops.radiology", WidgetType.METRICS, "Radiology", null, "RAD_WORKLIST", 60)), v -> single("ops.radiology",
                        radiologyItems(v))));
                out.add(statsPlan(c, Source.PHARMACY, List.of(spec("ops.pharmacy", WidgetType.METRICS, "Pharmacy", null, "PHARMACY_QUEUE", 65)), v -> single("ops.pharmacy",
                        items(List.of(item("pending", "Prescriptions to dispense", v.get("pendingPrescriptions"), null, null),
                                item("dispensed", "Dispensed on this day", v.get("dispensationsToday"), null, "success"),
                                item("expiring", "Stock batches expiring in 30 days", v.get("expiringIn30Days"), null, "warning"))))));
                out.add(statsPlan(c, Source.PATIENTS, List.of(spec("ops.patients", WidgetType.METRICS, "Patients", null, "PATIENT_SEARCH", 70)), v -> single("ops.patients",
                        items(List.of(item("registered", "Registered on this day", v.get("registrationsToday"), null, null),
                                item("total", "Registered at this hospital", v.get("registeredPatients"), null, null))))));
                if (p.any("finance.read", "billing.report.read")) {
                    out.add(statsPlan(c, Source.FINANCE, List.of(spec("ops.finance", WidgetType.METRICS, "Revenue", "Payments, invoices and claims", "BILLING_REPORTS", 75)),
                            v -> single("ops.finance", financeItems(v))));
                }
            }
        }
        if (p.any("administration.staff.leave.approve", "administration.staff.manage", "administration.manage", "staff.manage", "hospital.internal.manage")) {
            out.add(new Plan(List.of(spec("ops.leave", WidgetType.KPI, "Leave to approve", "Requests waiting for a decision", "LEAVE_APPROVALS", 35)),
                    () -> one("ops.leave", kpi(DelegatedClient.total(c.get("administration-service", "/api/v1/administration/leave-requests",
                            q("status", "REQUESTED", "page", 0, "size", 1))), null, null))));
        }
    }

    static String occupancyNote(Map<String, Object> ipd) {
        BigDecimal total = WidgetData.dec(ipd.get("totalBeds"));
        BigDecimal occupied = WidgetData.dec(ipd.get("occupiedBeds"));
        if (total.signum() <= 0) {
            return "No beds set up";
        }
        BigDecimal pct = occupied.multiply(BigDecimal.valueOf(100)).divide(total, 0, java.math.RoundingMode.HALF_UP);
        return pct + "% occupied (" + occupied + " of " + total + ")";
    }

    static List<Map<String, Object>> bedAlerts(Map<String, Object> ipd) {
        List<Map<String, Object>> a = new ArrayList<>();
        if (ipd.get("bedsReady") != null && WidgetData.dec(ipd.get("totalBeds")).signum() > 0 && WidgetData.dec(ipd.get("bedsReady")).signum() == 0) {
            a.add(alert("CRITICAL", "No bed is ready for a new admission.", "BED_BOARD"));
        }
        if (WidgetData.dec(ipd.get("bedsCleaning")).signum() > 0) {
            a.add(alert("INFO", WidgetData.dec(ipd.get("bedsCleaning")) + " beds are waiting for housekeeping.", "BED_BOARD"));
        }
        if (WidgetData.dec(ipd.get("emergencyOpen")).signum() > 0) {
            a.add(alert("INFO", WidgetData.dec(ipd.get("emergencyOpen")) + " emergency visits are open.", "EMERGENCY"));
        }
        return a;
    }

    static Map<String, Object> labItems(Map<String, Object> v) {
        return items(List.of(item("collect", "Samples to collect", v.get("pendingCollection"), null, null),
                item("inProcess", "Collected or received, results not entered", v.get("inProcess"), null, null),
                item("verify", "Results to verify", v.get("awaitingVerification"), null, "warning"),
                item("verified", "Verified on this day", v.get("verifiedToday"), null, "success"),
                item("critical", "Critical results on this day", v.get("criticalToday"), null, "danger")));
    }

    static Map<String, Object> radiologyItems(Map<String, Object> v) {
        return items(List.of(item("ordered", "Ordered, not scheduled", v.get("ordered"), null, null),
                item("scheduled", "Scheduled for this day", v.get("scheduledToday"), null, null),
                item("inProgress", "In progress", v.get("inProgress"), null, null),
                item("toReport", "Performed, awaiting report", v.get("awaitingReport"), null, "warning"),
                item("toVerify", "Reported, awaiting verification", v.get("awaitingVerification"), null, "warning"),
                item("verified", "Verified on this day", v.get("verifiedToday"), null, "success")));
    }

    static Map<String, Object> financeItems(Map<String, Object> v) {
        return items(List.of(item("collected", "Payments received on this day", v.get("collectedToday"), "INR", "success"),
                item("invoices", "Invoices issued on this day", v.get("invoicesIssuedToday"), null, null),
                item("outstanding", "Outstanding on issued invoices", v.get("outstandingAmount"), "INR", "warning"),
                item("unbilled", "Charges not yet invoiced", v.get("unbilledAmount"), "INR", null),
                item("claims", "Open insurance claims", v.get("openClaims"), null, null)));
    }

    // =================================================================================================== laboratory

    private static void laboratory(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        out.add(statsPlan(c, Source.LABORATORY, List.of(
                spec("lab.collect", WidgetType.KPI, "Samples to collect", "Ordered, sample not yet collected", "LAB_WORKLIST", 10),
                spec("lab.verify", WidgetType.KPI, "Results to verify", "Entered, awaiting verification", "LAB_WORKLIST", 20),
                spec("lab.critical", WidgetType.KPI, "Critical results", "Verified on this day and flagged critical", "LAB_WORKLIST", 30),
                spec("lab.status", WidgetType.BREAKDOWN, "Laboratory work", null, "LAB_WORKLIST", 50)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("lab.collect", kpi(v.get("pendingCollection"), null, null));
            m.put("lab.verify", kpi(v.get("awaitingVerification"), null, null));
            m.put("lab.critical", WidgetData.toned(kpi(v.get("criticalToday"), null, null), WidgetData.dec(v.get("criticalToday")).signum() > 0 ? "danger" : null));
            m.put("lab.status", labItems(v));
            return m;
        }));
        String status;
        String title;
        if (p.has("laboratory.result.verify")) {
            status = "RESULT_ENTERED";
            title = "Results to verify";
        } else if (p.has("laboratory.result.enter") && !p.has("laboratory.sample.collect")) {
            status = "RECEIVED";
            title = "Results to enter";
        } else {
            status = "ORDERED";
            title = "Samples to collect";
        }
        out.add(new Plan(List.of(spec("lab.worklist", WidgetType.WORKLIST, title, "Most urgent first", "LAB_WORKLIST", 40)), () -> {
            Object page = c.get("laboratory-service", "/api/v1/laboratory/orders", q("status", status, "page", 0, "size", PREVIEW));
            return one("lab.worklist", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> row(str(r.get("id")),
                    str(r.get("patientName")), str(r.get("serviceName")),
                    WidgetData.joined(" · ", str(r.get("patientUhid")), str(r.get("specimenNumber"))),
                    label(str(r.get("priority"))), "ROUTINE".equals(r.get("priority")) ? null : "warning", str(r.get("orderedAt")))).toList()));
        }));
    }

    // =================================================================================================== radiology

    private static void radiology(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        out.add(statsPlan(c, Source.RADIOLOGY, List.of(
                spec("rad.scheduled", WidgetType.KPI, "Scheduled for today", "Examinations booked for the day", "RAD_WORKLIST", 10),
                spec("rad.toReport", WidgetType.KPI, "Studies to report", "Performed, awaiting the radiologist's report", "RAD_WORKLIST", 20),
                spec("rad.toVerify", WidgetType.KPI, "Reports to verify", "Reported, awaiting verification", "RAD_WORKLIST", 30),
                spec("rad.status", WidgetType.BREAKDOWN, "Imaging work", null, "RAD_WORKLIST", 50)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("rad.scheduled", kpi(v.get("scheduledToday"), null, null));
            m.put("rad.toReport", kpi(v.get("awaitingReport"), null, null));
            m.put("rad.toVerify", kpi(v.get("awaitingVerification"), null, null));
            m.put("rad.status", radiologyItems(v));
            return m;
        }));
        String status;
        String title;
        if (p.has("radiology.report.verify")) {
            status = "REPORTED";
            title = "Reports to verify";
        } else if (p.has("radiology.report.write")) {
            status = "PERFORMED";
            title = "Studies to report";
        } else {
            status = "SCHEDULED";
            title = "Studies to perform";
        }
        out.add(new Plan(List.of(spec("rad.worklist", WidgetType.WORKLIST, title, "Most urgent first", "RAD_WORKLIST", 40)), () -> {
            Object page = c.get("radiology-service", "/api/v1/radiology/orders", q("status", status, "page", 0, "size", PREVIEW));
            return one("rad.worklist", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> row(str(r.get("id")),
                    str(r.get("patientName")), str(r.get("serviceName")),
                    WidgetData.joined(" · ", str(r.get("patientUhid")), str(r.get("roomName")), str(r.get("accessionNumber"))),
                    label(str(r.get("priority"))), "ROUTINE".equals(r.get("priority")) ? null : "warning",
                    str(r.get("scheduledAt") != null ? r.get("scheduledAt") : r.get("orderedAt")))).toList()));
        }));
    }

    // =================================================================================================== pharmacy

    private static void pharmacy(Ctx c, List<Plan> out) {
        out.add(statsPlan(c, Source.PHARMACY, List.of(
                spec("rx.pending", WidgetType.KPI, "Prescriptions to dispense", "Pending or partly dispensed", "PHARMACY_QUEUE", 10),
                spec("rx.dispensed", WidgetType.KPI, "Dispensed today", "Dispensations recorded on this day", "PHARMACY_QUEUE", 20),
                spec("rx.expiring", WidgetType.KPI, "Batches expiring in 30 days", "With stock on hand", "PHARMACY_STOCK", 40)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("rx.pending", kpi(v.get("pendingPrescriptions"), null, null));
            m.put("rx.dispensed", kpi(v.get("dispensationsToday"), null, null));
            m.put("rx.expiring", WidgetData.toned(kpi(v.get("expiringIn30Days"), null, null), WidgetData.dec(v.get("expiringIn30Days")).signum() > 0 ? "warning" : null));
            return m;
        }));
        out.add(new Plan(List.of(spec("rx.lowStock", WidgetType.KPI, "Low-stock medicines", "At or below the reorder level", "PHARMACY_STOCK", 30)),
                () -> {
                    long n = DelegatedClient.total(c.get("pharmacy-service", "/api/v1/pharmacy/alerts/low-stock", q("page", 0, "size", 1)));
                    return one("rx.lowStock", WidgetData.toned(kpi(n, null, null), n > 0 ? "warning" : null));
                }));
        out.add(new Plan(List.of(spec("rx.queue", WidgetType.WORKLIST, "Waiting at the pharmacy", "Prescriptions not yet dispensed", "PHARMACY_QUEUE", 50)), () -> {
            Object page = c.get("pharmacy-service", "/api/v1/pharmacy/prescriptions", q("status", "PENDING", "page", 0, "size", PREVIEW));
            return one("rx.queue", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> row(str(r.get("id")),
                    str(r.get("patientName")), str(r.get("prescriberName")) == null ? null : "By " + str(r.get("prescriberName")),
                    WidgetData.joined(" · ", str(r.get("patientUhid")), str(r.get("prescriptionNumber"))), "Pending", null,
                    str(r.get("issuedAt")))).toList()));
        }));
    }

    // =================================================================================================== front desk

    private static void frontDesk(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        out.add(statsPlan(c, Source.OPD, List.of(
                spec("desk.appointments", WidgetType.KPI, "Appointments", "Of the day; cancelled and unpaid holds excluded", "APPOINTMENTS", 10),
                spec("desk.opd", WidgetType.BREAKDOWN, "Appointments by status", null, "APPOINTMENTS", 50)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("desk.appointments", kpi(activeAppointments(v), null, null));
            m.put("desk.opd", items(List.of(item("booked", "Booked, not arrived", v.get("bookedToday"), null, null),
                    item("checkedIn", "Checked in or with the doctor", v.get("checkedInToday"), null, "info"),
                    item("completed", "Completed", v.get("completedToday"), null, "success"),
                    item("noShow", "No-shows", v.get("noShowToday"), null, null),
                    item("cancelled", "Cancelled", v.get("cancelledToday"), null, null))));
            return m;
        }));
        out.add(new Plan(List.of(spec("desk.waiting", WidgetType.WORKLIST, "Waiting now", "Checked in, not yet seen", "APPOINTMENTS", 20)), () -> {
            Object page = c.get("appointment-service", "/api/v1/appointments/appointments",
                    q("date", c.today(), "status", "CHECKED_IN", "page", 0, "size", PREVIEW));
            return one("desk.waiting", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> row(str(r.get("id")),
                    str(r.get("patientName")), str(r.get("doctorName")),
                    WidgetData.joined(" · ", str(r.get("patientUhid")), r.get("tokenNumber") == null ? null : "Token " + r.get("tokenNumber")),
                    "Waiting", "info", str(r.get("startTime")))).toList()));
        }));
        if (p.any("healthcare.consumer.read", "healthcare.consumer.create")) {
            out.add(statsPlan(c, Source.PATIENTS, List.of(spec("desk.registrations", WidgetType.KPI, "New registrations",
                    "Patients registered on this day", "PATIENT_SEARCH", 30)), v -> single("desk.registrations", kpi(v.get("registrationsToday"), null, null))));
        }
    }

    // =================================================================================================== beds

    private static void beds(Ctx c, List<Plan> out) {
        out.add(statsPlan(c, Source.IPD, List.of(
                spec("beds.ready", WidgetType.KPI, "Beds ready", "Clean, not blocked and free for a new admission", "BED_BOARD", 10),
                spec("beds.inpatients", WidgetType.KPI, "Inpatients now", "Admitted or with discharge started", "ADMISSIONS", 20),
                spec("beds.readiness", WidgetType.BREAKDOWN, "Beds by state", "Every bed in service", "BED_BOARD", 40),
                spec("beds.wards", WidgetType.TABLE, "Wards", "Occupied and ready beds per ward", "BED_BOARD", 50),
                spec("beds.alerts", WidgetType.ALERTS, "Needs attention", null, null, 5)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("beds.ready", kpi(v.get("bedsReady"), null, occupancyNote(v)));
            m.put("beds.inpatients", kpi(v.get("activeAdmissions"), null, WidgetData.dec(v.get("admissionsToday")) + " admitted, " + WidgetData.dec(v.get("dischargesToday")) + " discharged"));
            m.put("beds.readiness", items(List.of(item("ready", "Ready", v.get("bedsReady"), null, "success"),
                    item("occupied", "Occupied", v.get("occupiedBeds"), null, null),
                    item("cleaning", "Being cleaned", v.get("bedsCleaning"), null, "warning"),
                    item("maintenance", "Maintenance", v.get("bedsMaintenance"), null, null),
                    item("blocked", "Blocked", v.get("bedsBlocked"), null, null))));
            List<Map<String, Object>> rows = new ArrayList<>();
            if (v.get("wards") instanceof List<?> wards) {
                for (Object o : wards) {
                    if (o instanceof Map<?, ?> wm) {
                        Map<String, Object> w = WidgetData.map(wm);
                        rows.add(WidgetData.tableRow(str(w.get("wardId")), q("ward", str(w.get("wardName")), "beds", w.get("beds"),
                                "occupied", w.get("occupied"), "ready", w.get("ready"), "notReady", w.get("notReady"))));
                    }
                }
            }
            m.put("beds.wards", WidgetData.table(List.of(WidgetData.column("ward", "Ward", null), WidgetData.column("beds", "Beds", null),
                    WidgetData.column("occupied", "Occupied", null), WidgetData.column("ready", "Ready", null),
                    WidgetData.column("notReady", "Cleaning, maintenance or blocked", null)), rows, false));
            m.put("beds.alerts", WidgetData.alerts(bedAlerts(v)));
            return m;
        }));
        out.add(new Plan(List.of(spec("beds.discharging", WidgetType.KPI, "Discharges in progress", "Discharge started, not completed", "ADMISSIONS", 30)),
                () -> one("beds.discharging", kpi(DelegatedClient.total(c.get("admission-service", "/api/v1/admissions/admissions",
                        q("status", "DISCHARGE_INITIATED", "page", 0, "size", 1))), null, null))));
    }

    // =================================================================================================== billing and finance

    private static void billing(Ctx c, List<Plan> out) {
        Perms p = c.perms();
        out.add(new Plan(List.of(spec("bill.unpaid", WidgetType.WORKLIST, "Unpaid invoices", "Issued, nothing paid yet", "BILLING_ACCOUNTS", 10)), () -> {
            Object page = c.get("billing-service", "/api/v1/billing/invoices", q("status", "ISSUED", "page", 0, "size", PREVIEW));
            return one("bill.unpaid", worklist(DelegatedClient.total(page), DelegatedClient.rows(page).stream().map(r -> {
                Map<String, Object> row = row(str(r.get("id")), str(r.get("patientName")), str(r.get("invoiceNumber")),
                        str(r.get("patientUhid")), "Due", "warning", str(r.get("issuedAt")));
                row.put("amount", r.get("balanceDue"));
                row.put("unit", "INR");
                return row;
            }).toList()));
        }));
        out.add(new Plan(List.of(spec("bill.partPaid", WidgetType.KPI, "Part-paid invoices", "A balance is still due", "BILLING_ACCOUNTS", 20)),
                () -> one("bill.partPaid", kpi(DelegatedClient.total(c.get("billing-service", "/api/v1/billing/invoices",
                        q("status", "PARTIALLY_PAID", "page", 0, "size", 1))), null, null))));
        if (p.any("billing.read", "billing.refund.approve")) {
            out.add(new Plan(List.of(spec("bill.refunds", WidgetType.KPI, "Refunds to approve", "Requested, not yet approved", "REFUNDS", 30)),
                    () -> one("bill.refunds", kpi(DelegatedClient.total(c.get("billing-service", "/api/v1/billing/refunds",
                            q("status", "REQUESTED", "page", 0, "size", 1))), null, null))));
        }
        if (p.any("billing.payment.collect", "billing.report.read", "finance.read")) {
            out.add(statsPlan(c, Source.FINANCE, List.of(spec("bill.collected", WidgetType.KPI, "Collected today",
                    "Payments received; advance deposits excluded", "BILLING_REPORTS", 15)), v -> single("bill.collected",
                    kpi(v.get("collectedToday"), "INR", WidgetData.dec(v.get("invoicesIssuedToday")) + " invoices issued"))));
        }
    }

    private static void finance(Ctx c, List<Plan> out) {
        out.add(statsPlan(c, Source.FINANCE, List.of(
                spec("fin.collected", WidgetType.KPI, "Collected", "Payments received on this day; advance deposits excluded", "BILLING_REPORTS", 10),
                spec("fin.outstanding", WidgetType.KPI, "Outstanding", "Balance due on issued and part-paid invoices (all dates)", "BILLING_REPORTS", 20),
                spec("fin.unbilled", WidgetType.KPI, "Not yet invoiced", "Charges recorded but not on an invoice (all dates)", "BILLING_REPORTS", 30),
                spec("fin.summary", WidgetType.METRICS, "Revenue cycle", "Collections, invoices and claims are different things and are never added together",
                        "BILLING_DASHBOARD", 50)), v -> {
            Map<String, Map<String, Object>> m = new LinkedHashMap<>();
            m.put("fin.collected", kpi(v.get("collectedToday"), "INR", null));
            m.put("fin.outstanding", kpi(v.get("outstandingAmount"), "INR", null));
            m.put("fin.unbilled", kpi(v.get("unbilledAmount"), "INR", null));
            m.put("fin.summary", financeItems(v));
            return m;
        }));
    }
}

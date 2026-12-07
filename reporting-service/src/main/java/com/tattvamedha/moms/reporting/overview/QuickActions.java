package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.reporting.overview.DashboardModels.QuickAction;
import com.tattvamedha.moms.reporting.overview.Workspace.Perms;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Shortcuts per workspace. Each one opens an existing screen whose own API checks the same permission; clients map
 * {@code actionKey} to their own routes and ignore keys they do not know. Nothing here starts a clinical action
 * without a patient: ordering, prescribing and dose recording stay inside their patient-specific screens.
 */
final class QuickActions {

    private QuickActions() {
    }

    private record Def(String key, String label, Set<Workspace> workspaces, String... anyOf) {
    }

    private static final Set<Workspace> CLINICAL = Set.of(Workspace.DOCTOR);
    private static final List<Def> CATALOGUE = List.of(
            // platform
            new Def("CREATE_TENANT", "Create organisation", Set.of(Workspace.PLATFORM), "tenant.create"),
            new Def("TENANTS", "Organisations", Set.of(Workspace.PLATFORM), "tenant.read"),
            new Def("LICENSING", "Licensing", Set.of(Workspace.PLATFORM), "licensing.read"),
            new Def("HOSPITALS", "Hospitals", Set.of(Workspace.PLATFORM, Workspace.ORGANISATION), "hospital.read"),
            new Def("PLATFORM_USERS", "Platform users", Set.of(Workspace.PLATFORM), "platform.user.read", "auth.user.view"),
            // organisation and hospital administration
            new Def("STAFF", "Staff", Set.of(Workspace.ORGANISATION, Workspace.HOSPITAL_OPERATIONS),
                    "administration.staff.access.read", "administration.manage", "administration.staff.manage", "hospital.internal.manage"),
            new Def("ROLES", "Roles and access", Set.of(Workspace.ORGANISATION), "auth.role.view", "access.policy.view"),
            new Def("SUBSCRIPTION", "Subscription", Set.of(Workspace.ORGANISATION), "tenant.subscription.read"),
            new Def("BILLING_REPORTS", "Billing reports", Set.of(Workspace.ORGANISATION, Workspace.FINANCE, Workspace.BILLING), "billing.report.read"),
            new Def("HOSPITAL_REPORTS", "Hospital reports", Set.of(Workspace.HOSPITAL_OPERATIONS), "reports.dashboard.read"),
            new Def("LEAVE_APPROVALS", "Leave approvals", Set.of(Workspace.HOSPITAL_OPERATIONS),
                    "administration.staff.leave.approve", "administration.staff.manage", "administration.manage", "staff.manage", "hospital.internal.manage"),
            // front desk and patients
            new Def("REGISTER_PATIENT", "Register patient", Set.of(Workspace.FRONT_DESK, Workspace.HOSPITAL_OPERATIONS), "healthcare.consumer.create"),
            new Def("PATIENT_SEARCH", "Find patient", Set.of(Workspace.FRONT_DESK, Workspace.DOCTOR, Workspace.BILLING), "healthcare.consumer.read"),
            new Def("BOOK_APPOINTMENT", "Book appointment", Set.of(Workspace.FRONT_DESK), "appointment.book"),
            new Def("APPOINTMENTS", "Today's appointments", Set.of(Workspace.FRONT_DESK, Workspace.HOSPITAL_OPERATIONS), "appointment.read"),
            // doctor
            new Def("MY_OPD_QUEUE", "My OPD queue", CLINICAL, "appointment.consult"),
            new Def("MY_INPATIENTS", "My inpatients and rounds", CLINICAL, "treatment.encounter.manage"),
            new Def("CONSULTATIONS", "Consultation requests", CLINICAL, "treatment.read"),
            new Def("SUMMARY_DRAFTS", "Summary drafts", CLINICAL, "clinical.summary.draft"),
            // nursing
            new Def("MY_WARD", "My ward", Set.of(Workspace.NURSING), "admission.nursing.manage", "treatment.medication.administer"),
            new Def("SCAN_PATIENT", "Scan wristband", Set.of(Workspace.NURSING), "admission.nursing.manage", "treatment.medication.administer"),
            new Def("HANDOVERS", "Shift handover", Set.of(Workspace.NURSING), "admission.nursing.manage", "nursing.supervise", "nursing.coverage.manage"),
            new Def("STAFFING", "Ward staffing", Set.of(Workspace.NURSING), "nursing.supervise", "nursing.coverage.manage"),
            new Def("ROSTER", "Nursing roster", Set.of(Workspace.NURSING), "nursing.coverage.manage"),
            // admissions and beds
            new Def("ADMIT_PATIENT", "Admit patient", Set.of(Workspace.BEDS), "admission.admit"),
            new Def("BED_BOARD", "Bed board", Set.of(Workspace.BEDS, Workspace.HOSPITAL_OPERATIONS), "admission.read"),
            new Def("ADMISSIONS", "Admissions", Set.of(Workspace.BEDS, Workspace.HOSPITAL_OPERATIONS), "admission.read"),
            new Def("WARDS", "Wards", Set.of(Workspace.BEDS), "admission.ward.manage"),
            // diagnostics and pharmacy
            new Def("LAB_WORKLIST", "Laboratory worklist", Set.of(Workspace.LABORATORY),
                    "laboratory.read", "laboratory.sample.collect", "laboratory.result.enter"),
            new Def("RAD_WORKLIST", "Imaging worklist", Set.of(Workspace.RADIOLOGY), "radiology.read"),
            new Def("PHARMACY_QUEUE", "Dispense", Set.of(Workspace.PHARMACY), "pharmacy.dispense", "pharmacy.read"),
            new Def("PHARMACY_STOCK", "Pharmacy stock", Set.of(Workspace.PHARMACY), "pharmacy.read"),
            // billing
            new Def("BILLING_ACCOUNTS", "Patient accounts", Set.of(Workspace.BILLING), "billing.read"),
            new Def("NEW_BILL", "New bill", Set.of(Workspace.BILLING), "billing.invoice.create"),
            new Def("REFUNDS", "Refunds", Set.of(Workspace.BILLING, Workspace.FINANCE), "billing.refund.approve", "billing.refund.initiate"),
            new Def("BILLING_DASHBOARD", "Billing dashboard", Set.of(Workspace.FINANCE), "billing.report.read", "finance.read"),
            // destinations used only by "View all" links
            new Def("OPEN_ENCOUNTERS", "Consultations", Set.of(), "treatment.read"),
            new Def("EMERGENCY", "Emergency", Set.of(), "emergency.manage", "admission.read"));

    static List<QuickAction> forWorkspace(Workspace w, Perms perms) {
        List<QuickAction> out = new ArrayList<>();
        for (Def d : CATALOGUE) {
            if (d.workspaces().contains(w) && perms.any(d.anyOf())) {
                out.add(new QuickAction(d.key().toLowerCase(java.util.Locale.ROOT).replace('_', '-'), d.label(), d.key()));
            }
        }
        return out;
    }

    /**
     * Whether the caller can open the screen behind {@code key}. "View all" links are dropped when not, so a
     * widget never points to a screen that would refuse the person.
     */
    static boolean allowed(String key, Perms perms) {
        if (key == null) {
            return false;
        }
        for (Def d : CATALOGUE) {
            if (d.key().equals(key) && perms.any(d.anyOf())) {
                return true;
            }
        }
        return false;
    }

    /** Every key a client may receive (clients keep a matching route table). */
    static List<String> keys() {
        return CATALOGUE.stream().map(Def::key).distinct().toList();
    }
}

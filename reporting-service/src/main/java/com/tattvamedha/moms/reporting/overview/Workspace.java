package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.reporting.overview.DashboardModels.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Work areas a dashboard can show. Which ones a person may use is derived only from their effective permissions
 * (never from a role name), so a custom role gets the dashboards its permissions open. Choosing a workspace only
 * selects among those; it never adds a permission, and every widget is checked again on its own.
 */
public enum Workspace {

    PLATFORM("Platform", Level.PLATFORM),
    ORGANISATION("Organisation", Level.ORGANISATION),
    DOCTOR("Doctor", Level.HOSPITAL),
    NURSING("Nursing", Level.HOSPITAL),
    HOSPITAL_OPERATIONS("Hospital operations", Level.HOSPITAL),
    LABORATORY("Laboratory", Level.HOSPITAL),
    RADIOLOGY("Radiology", Level.HOSPITAL),
    PHARMACY("Pharmacy", Level.HOSPITAL),
    FRONT_DESK("Front desk", Level.HOSPITAL),
    BEDS("Admissions and beds", Level.HOSPITAL),
    BILLING("Billing", Level.HOSPITAL),
    FINANCE("Finance", Level.HOSPITAL);

    private final String label;
    private final Level level;

    Workspace(String label, Level level) {
        this.label = label;
        this.level = level;
    }

    public String label() {
        return label;
    }

    public Level level() {
        return level;
    }

    /**
     * The workspaces this person may use at {@code level}, most specific first: the first is the default.
     * A doctor who is also an administrator starts on the clinical dashboard and can switch.
     */
    public static List<Workspace> available(Level level, Perms p, boolean staffLinked, boolean platformUser) {
        List<Workspace> out = new ArrayList<>();
        switch (level) {
            case PLATFORM -> {
                if (platformUser && p.any("tenant.read", "hospital.read", "licensing.read", "platform.user.read")) {
                    out.add(PLATFORM);
                }
            }
            case ORGANISATION -> {
                if (p.any("hospital.read", "reports.dashboard.read", "finance.read", "billing.report.read")) {
                    out.add(ORGANISATION);
                }
            }
            case HOSPITAL -> {
                if (staffLinked && p.any("appointment.consult", "treatment.encounter.manage")) {
                    out.add(DOCTOR);
                }
                if (p.any("admission.nursing.manage", "treatment.medication.administer", "nursing.supervise")) {
                    out.add(NURSING);
                }
                if (p.has("reports.dashboard.read")) {
                    out.add(HOSPITAL_OPERATIONS);
                }
                if (p.any("laboratory.read", "laboratory.sample.collect", "laboratory.result.enter", "laboratory.result.verify")) {
                    out.add(LABORATORY);
                }
                if (p.has("radiology.read")) {
                    out.add(RADIOLOGY);
                }
                if (p.has("pharmacy.read")) {
                    out.add(PHARMACY);
                }
                if (p.has("appointment.read") && p.any("appointment.checkin", "appointment.book", "healthcare.consumer.create")) {
                    out.add(FRONT_DESK);
                }
                if (p.has("admission.read") && p.any("admission.admit", "admission.transfer", "admission.housekeeping.update",
                        "admission.ward.manage")) {
                    out.add(BEDS);
                }
                if (p.has("billing.read")) {
                    out.add(BILLING);
                }
                if (p.any("finance.read", "billing.report.read")) {
                    out.add(FINANCE);
                }
            }
            default -> {
            }
        }
        return out;
    }

    /** Permission set helper (hash-set lookups on the caller's effective permissions). */
    public record Perms(Set<String> codes) {

        public boolean has(String code) {
            return codes.contains(code);
        }

        public boolean any(String... candidates) {
            for (String c : candidates) {
                if (codes.contains(c)) {
                    return true;
                }
            }
            return false;
        }
    }
}

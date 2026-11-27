package com.tattvamedha.moms.administration.service;

import com.tattvamedha.moms.administration.dto.response.ModulePermissionResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessTemplateResponse;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class StaffAccessTemplateCatalog {

    private record Definition(String name, String authorityPrefix) {}

    private static final Map<String, Definition> MODULES = new LinkedHashMap<>();
    static {
        module("DASHBOARD", "Dashboard", "dashboard");
        module("HOSPITALS", "Hospitals", "hospital");
        module("DEPARTMENTS", "Departments", "department");
        module("ADMINISTRATION", "Administration & Staff", "administration");
        module("HEALTHCARE_CONSUMERS", "Healthcare Consumers", "healthcare.consumer");
        module("HEALTHCARE_SERVICES", "Healthcare Services", "healthcare.service");
        module("APPOINTMENTS", "Appointments", "appointment");
        module("TREATMENTS", "Treatment", "treatment");
        module("MEDICINES", "Medicines", "medicine");
        module("PHARMACY", "Pharmacy", "pharmacy");
        module("LABORATORY", "Laboratory", "laboratory");
        module("RADIOLOGY", "Radiology", "radiology");
        module("ADMISSIONS", "Admissions", "admission");
        module("BILLING", "Billing", "billing");
        module("RECORDS", "Medical Records", "records");
        module("INVENTORY", "Inventory", "inventory");
        module("NOTIFICATIONS", "Notifications", "notification");
        module("REPORTING", "Reporting", "reporting");
        module("AUDIT", "Audit", "audit");
        module("INTEGRATIONS", "Integrations", "integration");
    }

    private static void module(String code, String name, String prefix) {
        MODULES.put(code, new Definition(name, prefix));
    }

    public StaffAccessTemplateResponse template(StaffType type) {
        Map<String, int[]> rights = defaults(type);
        List<ModulePermissionResponse> permissions = new ArrayList<>();
        rights.forEach((moduleCode, bits) -> permissions.add(permission(moduleCode, bits)));
        return new StaffAccessTemplateResponse(
                type,
                recommendedRole(type),
                webRecommended(type),
                mobileRecommended(type),
                permissions
        );
    }

    public List<StaffAccessTemplateResponse> allTemplates() {
        List<StaffAccessTemplateResponse> result = new ArrayList<>();
        for (StaffType type : StaffType.values()) result.add(template(type));
        return result;
    }

    public ModulePermissionResponse permission(
            String moduleCode,
            boolean read,
            boolean create,
            boolean update,
            boolean delete,
            boolean approve,
            boolean export
    ) {
        String normalized = normalizeModule(moduleCode);
        Definition definition = MODULES.get(normalized);
        if (definition == null) throw new IllegalArgumentException("Unsupported module code: " + moduleCode);
        List<String> authorities = new ArrayList<>();
        if (read) authorities.add(definition.authorityPrefix() + ".read");
        if (create) authorities.add(definition.authorityPrefix() + ".create");
        if (update) authorities.add(definition.authorityPrefix() + ".update");
        if (delete) authorities.add(definition.authorityPrefix() + ".delete");
        if (approve) authorities.add(definition.authorityPrefix() + ".approve");
        if (export) authorities.add(definition.authorityPrefix() + ".export");
        return new ModulePermissionResponse(normalized, definition.name(), read, create, update, delete, approve, export, List.copyOf(authorities));
    }

    public String normalizeModule(String moduleCode) {
        return moduleCode == null ? "" : moduleCode.trim().toUpperCase();
    }

    public boolean supportedModule(String moduleCode) {
        return MODULES.containsKey(normalizeModule(moduleCode));
    }

    private ModulePermissionResponse permission(String moduleCode, int[] bits) {
        return permission(moduleCode, bits[0] == 1, bits[1] == 1, bits[2] == 1, bits[3] == 1, bits[4] == 1, bits[5] == 1);
    }

    private static int[] r() { return new int[]{1,0,0,0,0,0}; }
    private static int[] rw() { return new int[]{1,1,1,0,0,0}; }
    private static int[] crud() { return new int[]{1,1,1,1,0,0}; }
    private static int[] manage() { return new int[]{1,1,1,1,1,1}; }
    private static int[] ra() { return new int[]{1,0,0,0,1,0}; }
    private static int[] re() { return new int[]{1,0,0,0,0,1}; }

    private Map<String, int[]> defaults(StaffType type) {
        Map<String, int[]> p = new LinkedHashMap<>();
        p.put("DASHBOARD", r());
        switch (type) {
            case DOCTOR -> {
                p.put("APPOINTMENTS", rw()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", rw());
                p.put("MEDICINES", r()); p.put("LABORATORY", rw()); p.put("RADIOLOGY", rw());
                p.put("ADMISSIONS", r()); p.put("RECORDS", rw()); p.put("NOTIFICATIONS", r());
            }
            case NURSE, PARAMEDIC -> {
                p.put("APPOINTMENTS", r()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", rw());
                p.put("MEDICINES", r()); p.put("LABORATORY", r()); p.put("RADIOLOGY", r());
                p.put("ADMISSIONS", rw()); p.put("RECORDS", rw()); p.put("NOTIFICATIONS", r());
            }
            case PHARMACIST -> {
                p.put("PHARMACY", manage()); p.put("MEDICINES", rw()); p.put("INVENTORY", rw());
                p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", r()); p.put("REPORTING", re());
            }
            case LAB_TECHNICIAN -> {
                p.put("LABORATORY", manage()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", r());
                p.put("RECORDS", rw()); p.put("INVENTORY", r()); p.put("REPORTING", re());
            }
            case RADIOLOGY_TECHNICIAN -> {
                p.put("RADIOLOGY", manage()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", r());
                p.put("RECORDS", rw()); p.put("INVENTORY", r()); p.put("REPORTING", re());
            }
            case THERAPIST, PHYSIOTHERAPIST, DIETITIAN, COUNSELLOR -> {
                p.put("APPOINTMENTS", rw()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("TREATMENTS", rw());
                p.put("RECORDS", rw()); p.put("NOTIFICATIONS", r());
            }
            case ADMINISTRATOR -> {
                p.put("HOSPITALS", rw()); p.put("DEPARTMENTS", manage()); p.put("ADMINISTRATION", manage());
                p.put("HEALTHCARE_SERVICES", rw()); p.put("APPOINTMENTS", manage()); p.put("ADMISSIONS", manage());
                p.put("BILLING", ra()); p.put("INVENTORY", rw()); p.put("NOTIFICATIONS", rw());
                p.put("REPORTING", re()); p.put("AUDIT", r());
            }
            case RECEPTIONIST -> {
                p.put("HEALTHCARE_CONSUMERS", rw()); p.put("APPOINTMENTS", manage()); p.put("ADMISSIONS", rw());
                p.put("BILLING", r()); p.put("NOTIFICATIONS", r());
            }
            case HR -> {
                p.put("ADMINISTRATION", manage()); p.put("REPORTING", re()); p.put("AUDIT", r());
            }
            case FINANCE, BILLING -> {
                p.put("BILLING", manage()); p.put("HEALTHCARE_CONSUMERS", r()); p.put("REPORTING", re()); p.put("AUDIT", r());
            }
            case IT -> {
                p.put("ADMINISTRATION", r()); p.put("NOTIFICATIONS", manage()); p.put("AUDIT", re());
                p.put("INTEGRATIONS", manage()); p.put("REPORTING", r());
            }
            case SECURITY -> {
                p.put("HOSPITALS", r()); p.put("ADMISSIONS", r()); p.put("NOTIFICATIONS", r());
            }
            case HOUSEKEEPING -> {
                p.put("HOSPITALS", r()); p.put("ADMISSIONS", r());
            }
            case DRIVER -> {
                p.put("HOSPITALS", r()); p.put("NOTIFICATIONS", r());
            }
            case SUPPORT_STAFF, OTHER -> {
                p.put("HOSPITALS", r()); p.put("NOTIFICATIONS", r());
            }
        }
        return p;
    }

    private String recommendedRole(StaffType type) {
        return type.name();
    }

    private boolean webRecommended(StaffType type) {
        return switch (type) {
            case HOUSEKEEPING, DRIVER -> false;
            default -> true;
        };
    }

    private boolean mobileRecommended(StaffType type) {
        return switch (type) {
            case FINANCE, BILLING, HR -> false;
            default -> true;
        };
    }
}

package com.tattvamedha.moms.department.discovery;

import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.exception.InvalidRequestException;
import com.tattvamedha.moms.department.repository.DepartmentRepository;
import com.tattvamedha.moms.department.security.CurrentActor;
import com.tattvamedha.moms.department.security.DepartmentAccessGuard;
import com.tattvamedha.moms.department.service.DepartmentAuditService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which departments of a hospital appear in public healthcare discovery. Opt-in per department, audited. */
@Service
public class DepartmentPublicListingService {

    /** Departments patients book with or look for; administrative and support units are never offered. */
    static final List<String> PUBLIC_TYPES = List.of("CLINICAL", "SURGICAL", "DIAGNOSTIC", "THERAPEUTIC", "EMERGENCY",
            "CRITICAL_CARE", "LABORATORY", "RADIOLOGY", "PHARMACY", "OTHER");

    public record Item(UUID departmentId, boolean listed, String publicDescription) {
    }

    private final JdbcTemplate jdbc;
    private final DepartmentRepository departments;
    private final DepartmentAccessGuard guard;
    private final DepartmentAuditService audit;

    public DepartmentPublicListingService(JdbcTemplate jdbc, DepartmentRepository departments, DepartmentAccessGuard guard,
                                          DepartmentAuditService audit) {
        this.jdbc = jdbc;
        this.departments = departments;
        this.guard = guard;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listing(CurrentActor actor, UUID hospitalId) {
        UUID tenant = actor.organizationId();
        guard.requireHospitalScope(actor, tenant, hospitalId);
        return jdbc.query("""
                SELECT id, department_name, department_type, status, public_listed, public_description FROM departments
                WHERE tenant_id = ? AND hospital_id = ? AND NOT deleted ORDER BY department_name""", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("departmentId", rs.getObject(1, UUID.class));
            m.put("name", rs.getString(2));
            m.put("type", rs.getString(3));
            m.put("status", rs.getString(4));
            m.put("listed", rs.getBoolean(5));
            m.put("publicDescription", rs.getString(6));
            m.put("publishable", PUBLIC_TYPES.contains(rs.getString(3)));
            return m;
        }, tenant, hospitalId);
    }

    @Transactional
    public List<Map<String, Object>> update(CurrentActor actor, UUID hospitalId, List<Item> items) {
        UUID tenant = actor.organizationId();
        guard.requireHospitalScope(actor, tenant, hospitalId);
        if (items == null) items = List.of();
        for (Item item : items) {
            if (item.departmentId() == null) throw new InvalidRequestException("Each item needs a department.");
            Department d = departments.findByIdAndDeletedFalse(item.departmentId())
                    .filter(x -> Objects.equals(x.getTenantId(), tenant) && Objects.equals(x.getHospitalId(), hospitalId))
                    .orElseThrow(() -> new InvalidRequestException("A department in the list does not belong to this hospital."));
            String text = item.publicDescription() == null || item.publicDescription().isBlank() ? null : item.publicDescription().trim();
            if (text != null && text.length() > 600) throw new InvalidRequestException("A public description can be at most 600 characters.");
            if (item.listed() && !PUBLIC_TYPES.contains(d.getDepartmentType().name())) {
                throw new InvalidRequestException(d.getDepartmentName() + " is an administrative or support department and cannot be published.");
            }
            Map<String, Object> before = jdbc.queryForMap("SELECT public_listed, public_description FROM departments WHERE id = ?", d.getId());
            boolean changedListing = !Objects.equals(before.get("public_listed"), item.listed());
            boolean changedText = !Objects.equals(before.get("public_description"), text);
            if (!changedListing && !changedText) continue;
            jdbc.update("UPDATE departments SET public_listed = ?, public_description = ?, updated_at = NOW(), updated_by = ? WHERE id = ?",
                    item.listed(), text, actor.userId(), d.getId());
            audit.record(d, actor.userId(), item.listed() ? "PUBLIC_LISTING_ON" : "PUBLIC_LISTING_OFF", "DepartmentPublicListing", d.getId(),
                    "Public listing " + (item.listed() ? "on" : "off") + (changedText ? "; public description updated" : ""));
        }
        return listing(actor, hospitalId);
    }

    /** Listed, active departments of the given hospitals, with their active specialties. Public fields only. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> published(Collection<UUID> hospitalIds) {
        if (hospitalIds == null || hospitalIds.isEmpty()) return List.of();
        List<UUID> ids = new ArrayList<>(hospitalIds);
        String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        List<Map<String, Object>> rows = jdbc.query("SELECT id, tenant_id, hospital_id, department_name, short_name, department_type, "
                + "public_description, image_file_id FROM departments WHERE public_listed AND NOT deleted AND status = 'ACTIVE' "
                + "AND hospital_id IN (" + in + ") ORDER BY department_name", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("departmentId", rs.getObject(1, UUID.class));
            m.put("tenantId", rs.getObject(2, UUID.class));
            m.put("hospitalId", rs.getObject(3, UUID.class));
            m.put("name", rs.getString(4));
            m.put("shortName", rs.getString(5));
            m.put("type", rs.getString(6));
            m.put("description", rs.getString(7));
            m.put("imageFileId", rs.getObject(8, UUID.class));
            return m;
        }, ids.toArray());
        if (rows.isEmpty()) return rows;
        Map<UUID, List<String>> specialties = new HashMap<>();
        List<Object> depIds = rows.stream().map(r -> r.get("departmentId")).map(Object.class::cast).toList();
        jdbc.query("SELECT department_id, specialty_name FROM department_specialties WHERE active AND department_id IN ("
                + String.join(",", java.util.Collections.nCopies(depIds.size(), "?")) + ") ORDER BY specialty_name", rs -> {
            specialties.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2));
        }, depIds.toArray());
        for (Map<String, Object> r : rows) r.put("specialties", specialties.getOrDefault((UUID) r.get("departmentId"), List.of()));
        return rows;
    }
}

package com.tattvamedha.moms.administration.discovery;

import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.exception.InvalidRequestException;
import com.tattvamedha.moms.administration.exception.ResourceNotFoundException;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import com.tattvamedha.moms.administration.security.CurrentActor;
import com.tattvamedha.moms.administration.security.StaffAccessGuard;
import com.tattvamedha.moms.administration.service.StaffAuditService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A doctor's public profile (opt-in, audited) and the published-doctor projection for public discovery. */
@Service
public class DoctorPublicProfileService {

    public record ProfileRequest(Boolean listed, String bio, List<String> languages, Integer experienceYears, Boolean showPhoto,
                                 Boolean showQualifications, Boolean onlineConsultation) {
    }

    private final JdbcTemplate jdbc;
    private final StaffRepository staff;
    private final StaffAccessGuard guard;
    private final StaffAuditService audit;

    public DoctorPublicProfileService(JdbcTemplate jdbc, StaffRepository staff, StaffAccessGuard guard, StaffAuditService audit) {
        this.jdbc = jdbc;
        this.staff = staff;
        this.guard = guard;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> profile(CurrentActor actor, UUID staffId) {
        Staff s = staff.findByIdAndDeletedFalse(staffId).orElseThrow(() -> new ResourceNotFoundException("Staff member not found"));
        guard.requireRead(actor, s);
        return row(s);
    }

    @Transactional
    public Map<String, Object> update(CurrentActor actor, UUID staffId, ProfileRequest r) {
        Staff s = staff.findByIdAndDeletedFalse(staffId).orElseThrow(() -> new ResourceNotFoundException("Staff member not found"));
        guard.requireManage(actor, s);
        Map<String, Object> before = row(s);
        boolean listed = r.listed() != null ? r.listed() : Boolean.TRUE.equals(before.get("listed"));
        if (listed && !"DOCTOR".equals(s.getStaffType().name())) {
            throw new InvalidRequestException("Only doctors can have a public profile.");
        }
        if (listed && !"ACTIVE".equals(s.getStatus().name())) {
            throw new InvalidRequestException("Only an active staff member can be published.");
        }
        String bio = r.bio() == null ? (String) before.get("bio") : clean(r.bio(), 1500, "About the doctor");
        List<String> langs = r.languages() == null ? castList(before.get("languages")) : r.languages().stream().filter(Objects::nonNull)
                .map(String::trim).filter(x -> !x.isEmpty()).map(x -> x.replace(",", " ")).distinct().limit(10).toList();
        String languages = langs.isEmpty() ? null : String.join(",", langs);
        if (languages != null && languages.length() > 300) throw new InvalidRequestException("The languages list is too long.");
        Integer years = r.experienceYears() != null ? r.experienceYears() : (Integer) before.get("experienceYears");
        if (years != null && (years < 0 || years > 70)) throw new InvalidRequestException("Experience must be between 0 and 70 years.");
        boolean showPhoto = r.showPhoto() != null ? r.showPhoto() : Boolean.TRUE.equals(before.get("showPhoto"));
        boolean showQualifications = r.showQualifications() != null ? r.showQualifications() : Boolean.TRUE.equals(before.get("showQualifications"));
        boolean online = r.onlineConsultation() != null ? r.onlineConsultation() : Boolean.TRUE.equals(before.get("onlineConsultation"));
        boolean newlyListed = listed && !Boolean.TRUE.equals(before.get("listed"));
        jdbc.update("""
                INSERT INTO staff_public_profiles (staff_id, tenant_id, listed, bio, languages, experience_years, show_photo, show_qualifications,
                  online_consultation, published_at, updated_at, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? THEN NOW() END, NOW(), ?)
                ON CONFLICT (staff_id) DO UPDATE SET listed = EXCLUDED.listed, bio = EXCLUDED.bio, languages = EXCLUDED.languages,
                  experience_years = EXCLUDED.experience_years, show_photo = EXCLUDED.show_photo,
                  show_qualifications = EXCLUDED.show_qualifications, online_consultation = EXCLUDED.online_consultation,
                  published_at = COALESCE(EXCLUDED.published_at, CASE WHEN EXCLUDED.listed THEN staff_public_profiles.published_at END),
                  updated_at = NOW(), updated_by = EXCLUDED.updated_by, version = staff_public_profiles.version + 1""",
                s.getId(), s.getTenantId(), listed, bio, languages, years, showPhoto, showQualifications, online, newlyListed, actor.userId());
        audit.record(s, actor.userId(), newlyListed ? "PUBLIC_PROFILE_PUBLISHED" : (listed ? "PUBLIC_PROFILE_UPDATED" : "PUBLIC_PROFILE_UNLISTED"),
                "StaffPublicProfile", s.getId(), "Public doctor profile: listed " + listed);
        return row(s);
    }

    private Map<String, Object> row(Staff s) {
        List<Map<String, Object>> rows = jdbc.query("SELECT * FROM staff_public_profiles WHERE staff_id = ?", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("listed", rs.getBoolean("listed"));
            m.put("bio", rs.getString("bio"));
            m.put("languages", split(rs.getString("languages")));
            m.put("experienceYears", (Integer) rs.getObject("experience_years"));
            m.put("showPhoto", rs.getBoolean("show_photo"));
            m.put("showQualifications", rs.getBoolean("show_qualifications"));
            m.put("onlineConsultation", rs.getBoolean("online_consultation"));
            m.put("publishedAt", rs.getTimestamp("published_at") == null ? null : rs.getTimestamp("published_at").toInstant().toString());
            m.put("version", rs.getLong("version"));
            return m;
        }, s.getId());
        Map<String, Object> m = rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
        if (rows.isEmpty()) {
            m.put("listed", false); m.put("bio", null); m.put("languages", List.of()); m.put("experienceYears", null);
            m.put("showPhoto", true); m.put("showQualifications", true); m.put("onlineConsultation", false); m.put("publishedAt", null);
            m.put("version", null);
        }
        m.put("staffId", s.getId());
        m.put("displayName", s.getDisplayName());
        m.put("staffType", s.getStaffType().name());
        m.put("status", s.getStatus().name());
        m.put("publishable", "DOCTOR".equals(s.getStaffType().name()) && "ACTIVE".equals(s.getStatus().name()));
        return m;
    }

    /**
     * Listed, active doctors working (active assignment) in any of the given hospitals. Public fields only: name,
     * specialty, qualification titles, experience, languages, bio, photo (if allowed), registration-verified flag,
     * the hospitals and departments they work in. No contact details, registration numbers or addresses.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> published(Collection<UUID> hospitalIds, UUID onlyStaffId) {
        if (hospitalIds == null || hospitalIds.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(hospitalIds);
        String in = String.join(",", Collections.nCopies(hospitalIds.size(), "?"));
        String extra = "";
        if (onlyStaffId != null) {
            extra = " AND s.id = ?";
            args.add(onlyStaffId);
        }
        List<Map<String, Object>> doctors = jdbc.query("""
                SELECT DISTINCT s.id, s.tenant_id, s.display_name, s.designation, s.photo_file_id, s.gender,
                       pp.bio, pp.languages, pp.experience_years, pp.show_photo, pp.show_qualifications, pp.online_consultation,
                       prof.primary_specialty, prof.secondary_specialty, COALESCE(prof.verified, FALSE) AS verified
                FROM staff s
                JOIN staff_public_profiles pp ON pp.staff_id = s.id AND pp.listed
                LEFT JOIN staff_professional_profiles prof ON prof.staff_id = s.id
                WHERE NOT s.deleted AND s.status = 'ACTIVE' AND s.staff_type = 'DOCTOR'
                  AND EXISTS (SELECT 1 FROM staff_hospital_assignments ha WHERE ha.staff_id = s.id AND ha.active
                              AND (ha.end_date IS NULL OR ha.end_date >= CURRENT_DATE) AND ha.hospital_id IN (""" + in + "))" + extra
                + " ORDER BY s.display_name", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("staffId", rs.getObject("id", UUID.class));
            m.put("tenantId", rs.getObject("tenant_id", UUID.class));
            m.put("name", rs.getString("display_name"));
            m.put("designation", rs.getString("designation"));
            m.put("photoFileId", rs.getBoolean("show_photo") ? rs.getObject("photo_file_id", UUID.class) : null);
            m.put("gender", rs.getString("gender"));
            m.put("bio", rs.getString("bio"));
            m.put("languages", split(rs.getString("languages")));
            m.put("experienceYears", rs.getObject("experience_years"));
            m.put("onlineConsultation", rs.getBoolean("online_consultation"));
            m.put("specialty", rs.getString("primary_specialty"));
            m.put("secondarySpecialty", rs.getString("secondary_specialty"));
            m.put("registrationVerified", rs.getBoolean("verified"));
            m.put("_showQualifications", rs.getBoolean("show_qualifications"));
            return m;
        }, args.toArray());
        if (doctors.isEmpty()) return doctors;
        List<Object> ids = doctors.stream().map(d -> d.get("staffId")).map(Object.class::cast).toList();
        String din = String.join(",", Collections.nCopies(ids.size(), "?"));
        Map<UUID, List<String>> qualifications = new HashMap<>();
        jdbc.query("SELECT staff_id, degree_name FROM staff_qualifications WHERE staff_id IN (" + din + ") ORDER BY completed_year NULLS LAST, degree_name",
                rs -> { qualifications.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2)); }, ids.toArray());
        Map<UUID, List<Map<String, Object>>> hospitals = new HashMap<>();
        jdbc.query("SELECT DISTINCT staff_id, hospital_id, hospital_name FROM staff_hospital_assignments WHERE active AND (end_date IS NULL OR end_date >= CURRENT_DATE) "
                + "AND staff_id IN (" + din + ")", rs -> {
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("hospitalId", rs.getObject(2, UUID.class));
            h.put("hospitalName", rs.getString(3));
            hospitals.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(h);
        }, ids.toArray());
        Map<UUID, List<Map<String, Object>>> departments = new HashMap<>();
        jdbc.query("SELECT DISTINCT staff_id, hospital_id, department_id, department_name FROM staff_department_assignments WHERE active "
                + "AND (end_date IS NULL OR end_date >= CURRENT_DATE) AND staff_id IN (" + din + ")", rs -> {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("hospitalId", rs.getObject(2, UUID.class));
            d.put("departmentId", rs.getObject(3, UUID.class));
            d.put("departmentName", rs.getString(4));
            departments.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(d);
        }, ids.toArray());
        for (Map<String, Object> d : doctors) {
            UUID id = (UUID) d.get("staffId");
            boolean showQ = Boolean.TRUE.equals(d.remove("_showQualifications"));
            d.put("qualifications", showQ ? qualifications.getOrDefault(id, List.of()) : List.of());
            d.put("hospitals", hospitals.getOrDefault(id, List.of()));
            d.put("departments", departments.getOrDefault(id, List.of()));
        }
        return doctors;
    }

    private static String clean(String v, int max, String label) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (t.length() > max) throw new InvalidRequestException(label + " can be at most " + max + " characters.");
        return t;
    }

    @SuppressWarnings("unchecked")
    private static List<String> castList(Object o) {
        return o instanceof List<?> l ? (List<String>) l : List.of();
    }

    private static List<String> split(String v) {
        if (v == null || v.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String p : v.split(",")) if (!p.isBlank()) out.add(p.trim());
        return out;
    }
}

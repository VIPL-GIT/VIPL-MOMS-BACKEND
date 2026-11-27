package com.tattvamedha.moms.hospital.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hospital discovery for the MOMS Patient app: ACTIVE hospitals of one organisation, with public details only
 * (name, type, city, address, contact). Patients need it to choose where to book; nothing internal is returned.
 */
@RestController
public class HospitalDirectoryController {

    private final JdbcTemplate jdbc;

    public HospitalDirectoryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/hospitals/directory")
    @PreAuthorize("hasAuthority('patient.self.read') or hasAuthority('hospital.read')")
    @Transactional(readOnly = true)
    public Map<String, Object> directory(@RequestParam UUID tenantId, @RequestParam(required = false) String search,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        int safePage = Math.max(page, 0);
        String term = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%";
        List<Map<String, Object>> rows = jdbc.query("""
                SELECT h.id, h.hospital_name, h.hospital_type, h.mobile, h.email, h.website,
                       a.address_line1, a.address_line2, a.city, a.state, a.postal_code
                FROM hospitals h
                LEFT JOIN hospital_addresses a ON a.hospital_id = h.id AND a.primary_address AND a.active
                WHERE h.tenant_id = ? AND h.status = 'ACTIVE' AND NOT h.deleted
                  AND (?::text IS NULL OR lower(h.hospital_name) LIKE ?::text OR lower(coalesce(a.city, '')) LIKE ?::text)
                ORDER BY h.hospital_name, h.id
                LIMIT ? OFFSET ?""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("hospitalId", rs.getObject(1, UUID.class));
                    m.put("name", rs.getString(2));
                    m.put("type", rs.getString(3));
                    m.put("phone", rs.getString(4));
                    m.put("email", rs.getString(5));
                    m.put("website", rs.getString(6));
                    String line = rs.getString(7) == null ? null
                            : rs.getString(7) + (rs.getString(8) == null ? "" : ", " + rs.getString(8));
                    m.put("address", line);
                    m.put("city", rs.getString(9));
                    m.put("state", rs.getString(10));
                    m.put("postalCode", rs.getString(11));
                    return m;
                }, tenantId, term, term, term, safeSize + 1, safePage * safeSize);
        boolean hasNext = rows.size() > safeSize;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", hasNext ? rows.subList(0, safeSize) : rows);
        body.put("page", safePage);
        body.put("size", safeSize);
        body.put("hasNext", hasNext);
        return body;
    }
}

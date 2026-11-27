package com.tattvamedha.moms.tenant.controller;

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
 * Hospital organisations for the MOMS Patient app: the patient chooses one to link their hospital record and to
 * find its hospitals. ACTIVE organisations only, public name, logo and city; paged and searchable.
 */
@RestController
public class TenantDirectoryController {

    private final JdbcTemplate jdbc;

    public TenantDirectoryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/tenants/directory")
    @PreAuthorize("hasAuthority('patient.self.read') or hasAuthority('patient.self.link')")
    @Transactional(readOnly = true)
    public Map<String, Object> directory(@RequestParam(required = false) String search,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        int safePage = Math.max(page, 0);
        String term = search == null || search.isBlank() ? null
                : "%" + search.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%";
        List<Map<String, Object>> rows = jdbc.query("""
                SELECT t.id, t.tenant_name, t.logo_url, a.city, a.state
                FROM tenants t
                LEFT JOIN tenant_addresses a ON a.tenant_id = t.id AND a.primary_address AND a.active
                WHERE t.status = 'ACTIVE' AND NOT t.deleted
                  AND (?::text IS NULL OR lower(t.tenant_name) LIKE ?::text OR lower(coalesce(a.city, '')) LIKE ?::text)
                ORDER BY t.tenant_name, t.id
                LIMIT ? OFFSET ?""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("tenantId", rs.getObject(1, UUID.class));
                    m.put("name", rs.getString(2));
                    m.put("logoUrl", rs.getString(3));
                    m.put("city", rs.getString(4));
                    m.put("state", rs.getString(5));
                    return m;
                }, term, term, term, safeSize + 1, safePage * safeSize);
        boolean hasNext = rows.size() > safeSize;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", hasNext ? rows.subList(0, safeSize) : rows);
        body.put("page", safePage);
        body.put("size", safeSize);
        body.put("hasNext", hasNext);
        return body;
    }
}

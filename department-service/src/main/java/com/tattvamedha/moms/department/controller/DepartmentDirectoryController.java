package com.tattvamedha.moms.department.controller;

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
 * Department names for the MOMS Patient app (choose a speciality before a doctor): ACTIVE departments of one
 * hospital, ID and display names only. A hospital has a bounded number of departments, so this is not paged
 * beyond a hard limit of 500.
 */
@RestController
public class DepartmentDirectoryController {

    private final JdbcTemplate jdbc;

    public DepartmentDirectoryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/departments/directory")
    @PreAuthorize("hasAuthority('patient.self.read') or hasAuthority('department.read')")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> directory(@RequestParam UUID hospitalId) {
        return jdbc.query("""
                SELECT id, department_name, short_name, department_type FROM departments
                WHERE hospital_id = ? AND status = 'ACTIVE' AND NOT deleted
                ORDER BY department_name, id LIMIT 500""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("departmentId", rs.getObject(1, UUID.class));
                    m.put("name", rs.getString(2));
                    m.put("shortName", rs.getString(3));
                    m.put("type", rs.getString(4));
                    return m;
                }, hospitalId);
    }
}

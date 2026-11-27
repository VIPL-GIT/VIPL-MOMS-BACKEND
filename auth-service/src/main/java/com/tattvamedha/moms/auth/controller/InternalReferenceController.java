package com.tattvamedha.moms.auth.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shared {@code GET /internal/references/{type}/{id}} contract: auth-service still referring to a record owned by
 * another service. Service tokens only (the session filter lets session-less service tokens through on /internal/).
 * Every role assignment counts, whatever its status: an expired assignment is history that must keep its scope.
 */
@RestController
public class InternalReferenceController {

    private static final Logger log = LoggerFactory.getLogger(InternalReferenceController.class);

    private static final Map<String, List<String>> QUERIES = Map.of(
            "department", List.of(
                    "select count(*) from auth_user_role_assignments where department_id = ?",
                    "select count(*) from auth_user_accounts where primary_department_id = ?"));

    private final JdbcTemplate jdbc;

    public InternalReferenceController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/internal/references/{type}/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> references(@PathVariable String type, @PathVariable UUID id) {
        List<String> statements = QUERIES.get(type);
        if (statements == null) {
            return ResponseEntity.notFound().build();
        }
        long total = 0;
        for (String sql : statements) {
            Long n = jdbc.queryForObject(sql, Long.class, id);
            total += n == null ? 0 : n;
        }
        log.debug("Reference check type={} id={} references={}", type, id, total);
        return ResponseEntity.ok(Map.of("type", type, "id", id, "references", total));
    }
}

package com.tattvamedha.moms.common.reference;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /internal/references/{type}/{id}}: how many rows in this service still point at a record owned by
 * another service. Service tokens only. Unknown types return 404 so the caller fails closed.
 */
@RestController
public class InternalReferenceController {

    private static final Logger log = LoggerFactory.getLogger(InternalReferenceController.class);

    private final JdbcTemplate jdbc;
    private final Map<String, List<String>> queries;

    public InternalReferenceController(JdbcTemplate jdbc, List<ReferenceContributor> contributors) {
        this.jdbc = jdbc;
        Map<String, List<String>> merged = new LinkedHashMap<>();
        contributors.forEach(c -> c.references().forEach((type, sql) ->
                merged.computeIfAbsent(type, k -> new java.util.ArrayList<>()).addAll(sql)));
        this.queries = Map.copyOf(merged);
    }

    @GetMapping("/internal/references/{type}/{id}")
    @Transactional(readOnly = true)
    public ApiResponse<Map<String, Object>> references(@PathVariable String type, @PathVariable UUID id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean service = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> ServiceTokenIssuer.INTERNAL_AUTHORITY.equals(a.getAuthority()));
        if (!service) {
            log.warn("Reference check refused: caller is not a service account type={}", type);
            throw new AccessDeniedException("Service token required");
        }
        List<String> statements = queries.get(type);
        if (statements == null) {
            throw new ResourceNotFoundException("Reference type");
        }
        long total = 0;
        for (String sql : statements) {
            Long n = jdbc.queryForObject(sql, Long.class, id);
            total += n == null ? 0 : n;
        }
        // A pending or in-flight outbox event that mentions the record will create or carry a reference once it is
        // delivered; until then the record counts as in use (delayed producer).
        Long pending = jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events
                WHERE status IN ('PENDING', 'IN_FLIGHT') AND payload::text LIKE ?""", Long.class, "%" + id + "%");
        total += pending == null ? 0 : pending;
        log.debug("Reference check type={} id={} references={} pendingEvents={}", type, id, total, pending);
        return ApiResponse.ok(Map.of("type", type, "id", id, "references", total));
    }
}

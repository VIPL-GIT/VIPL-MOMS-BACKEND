package com.tattvamedha.moms.auth.controller;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Who should receive a staff alert, for notification-service (service tokens only).
 *
 * <ul>
 *   <li>{@code staffIds}: the user accounts of named staff members (for example the doctor of a checked-in patient).
 *   </li>
 *   <li>{@code authority}: every active user holding that permission at the hospital (for example everyone who
 *       collects lab samples). Always limited to the hospital given, so an alert never leaks to another hospital.
 *   </li>
 * </ul>
 * Only ACTIVE accounts with mobile or web access and current, non-revoked role assignments are returned. Bounded to
 * {@value #MAX} users per call. Returns IDs only: no names, contacts or clinical data.
 */
@RestController
public class InternalStaffRecipientsController {

    private static final Logger log = LoggerFactory.getLogger(InternalStaffRecipientsController.class);
    static final int MAX = 200;

    private final JdbcTemplate jdbc;

    public InternalStaffRecipientsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/internal/staff-recipients")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public Map<String, Object> recipients(@RequestParam UUID tenantId, @RequestParam(required = false) UUID hospitalId,
                                          @RequestParam(required = false) List<UUID> staffIds,
                                          @RequestParam(required = false) String authority) {
        Set<UUID> users = new LinkedHashSet<>();
        if (hospitalId == null) {
            // Organisation-wide audience (subscription and licence messages): active users of the organisation who
            // hold the permission through any current assignment. Named staff need a hospital.
            if (authority != null && authority.matches("[a-z][a-z0-9_.-]{2,99}")) {
                users.addAll(jdbc.queryForList("""
                        SELECT DISTINCT u.id FROM auth_user_accounts u
                        JOIN auth_user_role_assignments a ON a.user_account_id = u.id
                        JOIN auth_role_permissions rp ON rp.role_id = a.role_id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
                        JOIN auth_permissions p ON p.id = rp.permission_id AND p.status = 'ACTIVE'
                        WHERE p.code = ? AND u.organization_id = ? AND u.account_status = 'ACTIVE'
                          AND (u.mobile_access_enabled OR u.web_access_enabled)
                          AND a.status = 'ACTIVE' AND a.revoked_at IS NULL
                          AND (a.effective_until IS NULL OR a.effective_until > now())
                        LIMIT ?""", UUID.class, authority, tenantId, MAX));
            }
            return Map.of("userIds", users.stream().limit(MAX).toList());
        }
        if (staffIds != null && !staffIds.isEmpty()) {
            List<UUID> ids = staffIds.stream().distinct().limit(MAX).toList();
            String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            List<Object> params = new ArrayList<>(ids);
            params.add(tenantId);
            users.addAll(jdbc.queryForList("""
                    SELECT u.id FROM auth_user_accounts u
                    WHERE u.staff_id IN (%s) AND u.organization_id = ? AND u.account_status = 'ACTIVE'
                      AND (u.mobile_access_enabled OR u.web_access_enabled)""".formatted(in), UUID.class, params.toArray()));
        }
        if (authority != null && !authority.isBlank() && authority.matches("[a-z][a-z0-9_.]{2,99}")) {
            users.addAll(jdbc.queryForList("""
                    SELECT DISTINCT u.id FROM auth_user_accounts u
                    JOIN auth_user_role_assignments a ON a.user_account_id = u.id
                    JOIN auth_role_permissions rp ON rp.role_id = a.role_id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
                    JOIN auth_permissions p ON p.id = rp.permission_id AND p.status = 'ACTIVE'
                    WHERE p.code = ? AND u.organization_id = ? AND u.account_status = 'ACTIVE'
                      AND (u.mobile_access_enabled OR u.web_access_enabled)
                      AND a.status = 'ACTIVE' AND a.revoked_at IS NULL
                      AND (a.effective_until IS NULL OR a.effective_until > now())
                      AND (a.hospital_id = ? OR (a.hospital_id IS NULL AND u.primary_hospital_id = ?))
                    LIMIT ?""", UUID.class, authority, tenantId, hospitalId, hospitalId, MAX));
        }
        List<UUID> result = users.stream().limit(MAX).toList();
        log.debug("Staff recipients resolved hospitalId={} staffIds={} authority={} users={}",
                hospitalId, staffIds == null ? 0 : staffIds.size(), authority, result.size());
        return Map.of("userIds", result);
    }
}

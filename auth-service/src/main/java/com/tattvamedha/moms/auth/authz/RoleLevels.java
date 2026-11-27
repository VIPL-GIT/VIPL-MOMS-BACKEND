package com.tattvamedha.moms.auth.authz;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Administration levels of roles (auth_roles.admin_level). An administrator may create, change the permissions of
 * and assign only roles strictly below their own highest level; the prime super administrator is above everyone.
 * Levels describe administrative reach only — they never grant clinical sign-off, which stays with permissions.
 */
@Component
public class RoleLevels {

    public static final int PRIME = 100;
    public static final int PLATFORM_ADMIN = 90;
    public static final int TENANT_SUPER_ADMIN = 80;
    public static final int TENANT_ADMIN = 75;
    public static final int HOSPITAL_SUPER_ADMIN = 70;
    public static final int HOSPITAL_ADMIN = 60;
    public static final int DEPARTMENT_HEAD = 50;
    public static final int OPERATIONAL = 10;
    public static final int PATIENT = 0;

    private final JdbcTemplate jdbc;

    public RoleLevels(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static String name(int level) {
        if (level >= PRIME) return "Platform super administrator";
        if (level >= PLATFORM_ADMIN) return "Platform administrator";
        if (level >= TENANT_SUPER_ADMIN) return "Tenant super administrator";
        if (level >= TENANT_ADMIN) return "Tenant administrator";
        if (level >= HOSPITAL_SUPER_ADMIN) return "Hospital super administrator";
        if (level >= HOSPITAL_ADMIN) return "Hospital administrator";
        if (level >= DEPARTMENT_HEAD) return "Department head";
        if (level > PATIENT) return "Operational / clinical staff";
        return "MOMS Patient app";
    }

    /** The user's highest level among their active, effective role assignments (0 when none). */
    public int actorLevel(UUID userId) {
        if (userId == null) {
            return 0;
        }
        Integer level = jdbc.queryForObject("""
                SELECT COALESCE(MAX(r.admin_level), 0) FROM auth_user_role_assignments a
                JOIN auth_roles r ON r.id = a.role_id
                WHERE a.user_account_id = ? AND a.status = 'ACTIVE' AND r.status = 'ACTIVE'
                  AND a.effective_from <= now() AND (a.effective_until IS NULL OR a.effective_until > now())""",
                Integer.class, userId);
        return level == null ? 0 : level;
    }

    public int roleLevel(UUID roleId) {
        if (roleId == null) {
            return OPERATIONAL;
        }
        List<Integer> rows = jdbc.queryForList("SELECT admin_level FROM auth_roles WHERE id = ?", Integer.class, roleId);
        return rows.isEmpty() ? OPERATIONAL : rows.get(0);
    }
}

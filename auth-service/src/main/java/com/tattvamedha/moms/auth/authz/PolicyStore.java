package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.auth.authz.PolicyModel.Assignment;
import com.tattvamedha.moms.auth.authz.PolicyModel.Decision;
import com.tattvamedha.moms.auth.authz.PolicyModel.Delegation;
import com.tattvamedha.moms.auth.authz.PolicyModel.GlobalPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.PermissionDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.RoleDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.TenantPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.UserData;
import com.tattvamedha.moms.common.authz.AuthzKeys;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Loads the policy from PostgreSQL and keeps it in memory, keyed by revision. The revision table is bumped by
 * database triggers, so every cached part is reloaded exactly when something it depends on changed, whichever
 * code path (or instance) made the change. Steady-state cost of a resolution is one indexed query.
 */
@Component
public class PolicyStore {

    private static final Logger log = LoggerFactory.getLogger(PolicyStore.class);
    private static final Set<String> ACTIVE_ACCOUNT_STATES = Set.of("ACTIVE", "LOCKED", "FIRST_LOGIN_SETUP_REQUIRED");
    private static final int MAX_USERS = 100_000;

    public record Revisions(long global, long tenant, long user) {
        public String stamp() {
            return AuthzKeys.stamp(global, tenant, user);
        }
    }

    private final JdbcTemplate jdbc;
    private final AtomicReference<GlobalPolicy> global = new AtomicReference<>();
    private final Map<UUID, TenantPolicy> tenants = new ConcurrentHashMap<>();
    private final Map<UUID, UserData> users = new ConcurrentHashMap<>();
    private final LongAdder queries = new LongAdder();

    public PolicyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long queryCount() {
        return queries.sum();
    }

    public Revisions revisions(UUID tenantId, UUID userId) {
        queries.increment();
        String tenantKey = AuthzKeys.tenant(tenantId);
        String userKey = AuthzKeys.user(userId);
        long[] r = new long[3];
        jdbc.query("SELECT scope_key, revision FROM auth_authz_revisions WHERE scope_key IN (?, ?, ?)", rs -> {
            String key = rs.getString(1);
            long value = rs.getLong(2);
            if (AuthzKeys.GLOBAL.equals(key)) {
                r[0] = value;
            } else if (tenantKey.equals(key)) {
                r[1] = value;
            } else if (userKey.equals(key)) {
                r[2] = value;
            }
        }, AuthzKeys.GLOBAL, tenantKey, userKey);
        return new Revisions(r[0], r[1], r[2]);
    }

    /** Revision rows changed since the given instant (for publishing to Redis). */
    public Map<String, Long> changedSince(Instant since) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("SELECT scope_key, revision FROM auth_authz_revisions WHERE changed_at > ?",
                rs -> { out.put(rs.getString(1), rs.getLong(2)); }, Timestamp.from(since));
        return out;
    }

    public GlobalPolicy global(long revision) {
        GlobalPolicy current = global.get();
        if (current != null && current.revision() == revision) {
            return current;
        }
        GlobalPolicy loaded = loadGlobal(revision);
        global.set(loaded);
        return loaded;
    }

    public TenantPolicy tenant(UUID tenantId, long revision) {
        if (tenantId == null) {
            return null;
        }
        TenantPolicy current = tenants.get(tenantId);
        if (current != null && current.revision() == revision) {
            return current;
        }
        TenantPolicy loaded = loadTenant(tenantId, revision);
        tenants.put(tenantId, loaded);
        return loaded;
    }

    public UserData user(UUID userId, long revision) {
        UserData current = users.get(userId);
        if (current != null && current.revision() == revision) {
            return current;
        }
        UserData loaded = loadUser(userId, revision);
        if (users.size() >= MAX_USERS) {
            users.clear();
        }
        users.put(userId, loaded);
        return loaded;
    }

    /** Cached user data regardless of revision (used only to guess the tenant before reading revisions). */
    public UserData cachedUser(UUID userId) {
        return users.get(userId);
    }

    public void evictAll() {
        global.set(null);
        tenants.clear();
        users.clear();
    }

    // ------------------------------------------------------------------ loading

    private GlobalPolicy loadGlobal(long revision) {
        queries.add(4);
        Map<UUID, PermissionDef> permissions = new HashMap<>();
        Map<String, PermissionDef> byCode = new HashMap<>();
        jdbc.query("SELECT id, code, protected_permission, status, scope_type, module_code FROM auth_permissions", rs -> {
            PermissionDef p = new PermissionDef(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3),
                    "ACTIVE".equals(rs.getString(4)), rs.getString(5), rs.getString(6));
            permissions.put(p.id(), p);
            byCode.put(p.code(), p);
        });
        Map<UUID, RoleDef> roles = new HashMap<>();
        jdbc.query("SELECT id, code, name, policy_locked, status, owner_tenant_id, owner_hospital_id, assignable_scope "
                + "FROM auth_roles", rs -> {
            RoleDef r = new RoleDef(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                    "ACTIVE".equals(rs.getString(5)), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class),
                    rs.getString(8));
            roles.put(r.id(), r);
        });
        Map<UUID, Map<UUID, Decision>> defaults = new HashMap<>();
        jdbc.query("SELECT role_id, permission_id, effect FROM auth_role_permissions WHERE status = 'ACTIVE'", rs -> {
            defaults.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>())
                    .put(rs.getObject(2, UUID.class), Decision.valueOf(rs.getString(3)));
        });
        Map<UUID, Delegation> tenantDelegation = new HashMap<>();
        Map<UUID, Delegation> hospitalDelegation = new HashMap<>();
        jdbc.query("SELECT permission_id, target_scope, allow_grant, allow_deny FROM auth_permission_delegation_rules "
                + "WHERE tenant_id IS NULL AND active", rs -> {
            Delegation d = new Delegation(rs.getBoolean(3), rs.getBoolean(4));
            ("TENANT".equals(rs.getString(2)) ? tenantDelegation : hospitalDelegation).put(rs.getObject(1, UUID.class), d);
        });
        log.info("Loaded permission policy revision={} permissions={} roles={}", revision, permissions.size(), roles.size());
        return new GlobalPolicy(revision, Map.copyOf(permissions), Map.copyOf(byCode), Map.copyOf(roles),
                Map.copyOf(defaults), Map.copyOf(tenantDelegation), Map.copyOf(hospitalDelegation));
    }

    private TenantPolicy loadTenant(UUID tenantId, long revision) {
        queries.add(2);
        Map<UUID, Map<UUID, Decision>> tenantOverrides = new HashMap<>();
        Map<UUID, Map<UUID, Map<UUID, Decision>>> hospitalOverrides = new HashMap<>();
        jdbc.query("SELECT hospital_id, role_id, permission_id, decision FROM auth_role_permission_overrides "
                + "WHERE tenant_id = ?", rs -> {
            UUID hospital = rs.getObject(1, UUID.class);
            UUID role = rs.getObject(2, UUID.class);
            Map<UUID, Map<UUID, Decision>> target = hospital == null ? tenantOverrides
                    : hospitalOverrides.computeIfAbsent(hospital, k -> new HashMap<>());
            target.computeIfAbsent(role == null ? PolicyModel.ALL_ROLES : role, k -> new HashMap<>())
                    .put(rs.getObject(3, UUID.class), Decision.valueOf(rs.getString(4)));
        }, tenantId);
        Map<UUID, Delegation> limits = new HashMap<>();
        jdbc.query("SELECT permission_id, allow_grant, allow_deny FROM auth_permission_delegation_rules "
                + "WHERE tenant_id = ? AND target_scope = 'HOSPITAL' AND active", rs -> {
            limits.put(rs.getObject(1, UUID.class), new Delegation(rs.getBoolean(2), rs.getBoolean(3)));
        }, tenantId);
        return new TenantPolicy(tenantId, revision, tenantOverrides, hospitalOverrides, limits);
    }

    private UserData loadUser(UUID userId, long revision) {
        queries.add(3);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT account_status, prime_super_admin, organization_id, primary_hospital_id "
                        + "FROM auth_user_accounts WHERE id = ?", userId);
        if (rows.isEmpty()) {
            return new UserData(userId, revision, false, false, false, null, null, List.of(), Set.of());
        }
        Map<String, Object> row = rows.get(0);
        List<Assignment> assignments = new ArrayList<>();
        jdbc.query("SELECT role_id, organization_id, hospital_id, effective_from, effective_until "
                + "FROM auth_user_role_assignments WHERE user_account_id = ? AND status = 'ACTIVE'", rs -> {
            Timestamp from = rs.getTimestamp(4);
            Timestamp until = rs.getTimestamp(5);
            assignments.add(new Assignment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), from == null ? null : from.toInstant(),
                    until == null ? null : until.toInstant()));
        }, userId);
        Set<String> grants = new HashSet<>(jdbc.queryForList(
                "SELECT authority_code FROM auth_staff_authority_grants WHERE user_account_id = ?", String.class, userId));
        grants.removeIf(code -> code == null || code.isBlank());
        return new UserData(userId, revision, true,
                ACTIVE_ACCOUNT_STATES.contains(String.valueOf(row.get("account_status"))),
                Boolean.TRUE.equals(row.get("prime_super_admin")),
                (UUID) row.get("organization_id"), (UUID) row.get("primary_hospital_id"),
                List.copyOf(assignments), Set.copyOf(grants));
    }
}

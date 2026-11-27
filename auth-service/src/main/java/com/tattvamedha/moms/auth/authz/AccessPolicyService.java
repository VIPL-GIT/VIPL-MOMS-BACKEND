package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.auth.authz.PolicyModel.Decision;
import com.tattvamedha.moms.auth.authz.PolicyModel.Delegation;
import com.tattvamedha.moms.auth.authz.PolicyModel.GlobalPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.PermissionDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.RoleDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.TenantPolicy;
import com.tattvamedha.moms.auth.dto.access.AccessDtos.*;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import com.tattvamedha.moms.auth.exception.AccessPolicyViolationException;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.ResourceNotFoundException;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Access & Permissions administration: the permission catalogue, role policies at platform, organisation and
 * hospital scope (INHERIT / ALLOW / DENY), delegation limits, previews and the change history.
 *
 * <p>Writes run in their own transaction and the returned views are computed after commit, so the in-memory
 * policy cache never sees uncommitted data. Every write is validated on the server: scope of the administrator,
 * protected permissions, locked roles, delegation limits and "no granting to a role you hold yourself".
 */
@Service
public class AccessPolicyService {

    private static final Logger log = LoggerFactory.getLogger(AccessPolicyService.class);

    public static final String VIEW = "access.policy.view";
    public static final String PLATFORM_MANAGE = "access.policy.platform.manage";
    public static final String TENANT_MANAGE = "access.policy.tenant.manage";
    public static final String HOSPITAL_MANAGE = "access.policy.hospital.manage";
    public static final String AUDIT = "access.policy.audit.read";

    static final String MSG_PLATFORM_ONLY = "This permission can only be managed by the Platform Administrator.";
    static final String MSG_OWN_TENANT = "You can only manage permissions within your assigned tenant.";
    static final String MSG_HOSPITAL = "You do not have permission to change settings for this hospital.";
    static final String MSG_PROTECTED = "The selected permission is protected and cannot be delegated.";

    private static final Set<String> SENSITIVE_CATEGORIES = Set.of("APPROVE", "DELETE", "MANAGE");
    private static final Set<String> SENSITIVE_MODULES = Set.of("ACCESS", "AUTH", "PLATFORM", "BILLING", "FINANCE");

    /** The authenticated administrator (identity from the verified token only). */
    public record Actor(UUID userId, boolean prime) {
    }

    /** A normalised scope: tenant/hospital validated against hospital-service. */
    record Scope(String type, UUID tenantId, UUID hospitalId) {
    }

    private final PolicyStore store;
    private final EffectivePermissionResolver resolver;
    private final HospitalTenantLookup hospitals;
    private final JdbcTemplate jdbc;
    private final RoleRepository roles;
    private final TransactionTemplate tx;
    private final AuthzRevisionPublisher publisher;
    /** Role administration levels (set by Spring; tests that build the service by hand may leave it unset). */
    private RoleLevels levels;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRoleLevels(RoleLevels levels) {
        this.levels = levels;
    }

    public AccessPolicyService(PolicyStore store, EffectivePermissionResolver resolver, HospitalTenantLookup hospitals,
                               JdbcTemplate jdbc, RoleRepository roles, TransactionTemplate tx,
                               AuthzRevisionPublisher publisher) {
        this.store = store;
        this.resolver = resolver;
        this.hospitals = hospitals;
        this.jdbc = jdbc;
        this.roles = roles;
        this.tx = tx;
        this.publisher = publisher;
    }

    // ================================================================== my access

    public MyAccess me(Actor actor, UUID hospitalId) {
        EffectiveAccess a = resolver.load(actor.userId(), hospitalId);
        return new MyAccess(a.userId(), a.tenantId(), a.hospitalId(), a.requestedHospitalId(), a.hospitalAuthorized(),
                a.stamp(), a.active() ? List.copyOf(new TreeSet<>(a.permissions())) : List.of(),
                List.copyOf(a.roles()), a.authorizedHospitals(), actor.prime());
    }

    public CheckResponse check(Actor actor, CheckRequest request) {
        EffectiveAccess a = resolver.load(actor.userId(), request.hospitalId());
        boolean allowed = a.active() && a.hospitalAuthorized() && a.has(request.permission());
        return new CheckResponse(request.permission(), request.hospitalId(), allowed);
    }

    // ================================================================== catalogue

    public List<ModuleView> modules() {
        return jdbc.query("SELECT code, display_name, description, display_order FROM auth_permission_modules "
                        + "ORDER BY display_order, display_name",
                (rs, i) -> new ModuleView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
    }

    public List<PermissionView> permissions(String module, String submodule, String search, String scope) {
        GlobalPolicy g = global();
        String q = search == null ? null : search.trim().toLowerCase(Locale.ROOT);
        return catalogue().stream()
                .filter(c -> module == null || module.isBlank() || module.equalsIgnoreCase(c.moduleCode))
                .filter(c -> submodule == null || submodule.isBlank() || submodule.equalsIgnoreCase(c.submoduleCode))
                .filter(c -> scope == null || scope.isBlank() || scope.equalsIgnoreCase(c.scopeType))
                .filter(c -> q == null || q.isEmpty() || c.code.contains(q)
                        || c.displayName.toLowerCase(Locale.ROOT).contains(q)
                        || (c.description != null && c.description.toLowerCase(Locale.ROOT).contains(q)))
                .map(c -> view(c, g))
                .toList();
    }

    public PermissionView permission(String code) {
        GlobalPolicy g = global();
        return catalogue().stream().filter(c -> c.code.equals(code)).findFirst().map(c -> view(c, g))
                .orElseThrow(() -> new ResourceNotFoundException("Permission not found"));
    }

    private PermissionView view(CatalogueRow c, GlobalPolicy g) {
        Delegation t = g.tenantDelegation(c.id);
        Delegation h = g.hospitalDelegation().getOrDefault(c.id, Delegation.NONE);
        return new PermissionView(c.code, c.displayName, c.description, c.moduleCode, c.moduleName, c.submoduleCode,
                c.submoduleName, c.actionCode, c.category, c.scopeType, c.protectedPermission, c.active, c.displayOrder,
                !c.protectedPermission && t.grant(), !c.protectedPermission && t.deny(),
                !c.protectedPermission && h.grant(), !c.protectedPermission && h.deny());
    }

    // ================================================================== roles

    public List<RoleView> roles(Actor actor, UUID tenantId, String search) {
        EffectiveAccess base = resolver.load(actor.userId(), null);
        boolean platform = actor.prime() || base.has(PLATFORM_MANAGE);
        if (!platform && !base.has(VIEW) && !base.has("auth.role.view")) {
            throw new AccessPolicyViolationException("You do not have permission to view roles.");
        }
        UUID visibleTenant = platform ? tenantId : base.tenantId();
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return roles.findAll().stream()
                .filter(r -> r.getStatus() != RoleStatus.ARCHIVED)
                .filter(r -> r.getOwnerTenantId() == null || (platform && tenantId == null)
                        || r.getOwnerTenantId().equals(visibleTenant))
                .filter(r -> platform || !"PLATFORM".equals(r.getAssignableScope()))
                .filter(r -> q.isEmpty() || r.getCode().toLowerCase(Locale.ROOT).contains(q)
                        || r.getName().toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing(Role::getName, String.CASE_INSENSITIVE_ORDER))
                .map(AccessPolicyService::roleView)
                .toList();
    }

    /**
     * Creates an organisation- or hospital-owned role. Platform administrators may create any; an organisation
     * administrator (role creation + organisation access settings) creates roles in their organisation; a hospital
     * administrator (hospital access settings) creates roles of their own hospital only. The new role's level must be
     * below the creator's own level, and a template only contributes permissions the creator may delegate there.
     */
    public RoleView createRole(Actor actor, CreateTenantRoleRequest request) {
        EffectiveAccess base = resolver.load(actor.userId(), null);
        boolean platform = actor.prime() || base.has(PLATFORM_MANAGE);
        UUID tenant = request.tenantId();
        UUID hospital = request.hospitalId();
        if (!platform) {
            if (base.tenantId() == null || (tenant != null && !tenant.equals(base.tenantId()))) {
                throw new AccessPolicyViolationException(MSG_OWN_TENANT);
            }
            tenant = base.tenantId();
            boolean tenantManager = base.has("auth.role.create") && base.has(TENANT_MANAGE);
            if (!tenantManager) {
                // Hospital administrators: only roles of their own hospital.
                UUID own = hospital != null ? hospital : base.hospitalId();
                EffectiveAccess h = own == null ? null : resolver.load(actor.userId(), own);
                boolean hospitalManager = h != null && h.active() && h.hospitalAuthorized() && own.equals(h.hospitalId())
                        && h.has(HOSPITAL_MANAGE);
                if (!hospitalManager) {
                    throw new AccessPolicyViolationException("You do not have permission to create roles.");
                }
                hospital = own;
            }
        }
        if (hospital != null) {
            UUID owner = hospitals.tenantOf(hospital)
                    .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
            if (tenant == null || !owner.equals(tenant)) {
                throw new InvalidRequestException("The hospital does not belong to the selected organisation.");
            }
        }
        int actorLevel = actor.prime() || levels == null ? RoleLevels.PRIME : levels.actorLevel(actor.userId());
        int level = request.adminLevel() == null ? RoleLevels.OPERATIONAL : request.adminLevel();
        if (level < RoleLevels.OPERATIONAL || level >= actorLevel) {
            throw new AccessPolicyViolationException("You cannot create a role above your permitted administration level.");
        }
        Role template = null;
        if (request.templateRoleId() != null) {
            template = roles.findById(request.templateRoleId())
                    .filter(r -> r.getOwnerTenantId() == null || r.getOwnerTenantId().equals(request.tenantId() != null ? request.tenantId() : base.tenantId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Role not found"));
            if (!platform && template.getAdminLevel() >= actorLevel) {
                throw new AccessPolicyViolationException("You cannot copy a role at or above your administration level.");
            }
        }
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (roles.existsByCode(code)) {
            throw new ConflictException("A role with this code already exists. Choose another code.");
        }
        UUID ownerTenant = tenant;
        UUID ownerHospital = hospital;
        Role saved = tx.execute(status -> {
            Role role = new Role();
            role.setCode(code);
            role.setName(request.name().trim());
            role.setDescription(request.description());
            role.setSystemDefined(false);
            role.setStatus(RoleStatus.ACTIVE);
            role.setOwnerTenantId(ownerTenant);
            role.setOwnerHospitalId(ownerHospital);
            role.setAssignableScope("HOSPITAL");
            role.setAdminLevel(level);
            role.setCreatedBy(actor.userId());
            Role r = roles.save(role);
            audit(actor, "ROLE_CREATED", null, r.getId(), r.getCode(), ownerTenant == null ? "PLATFORM"
                    : ownerHospital == null ? "TENANT" : "HOSPITAL", ownerTenant, ownerHospital, null,
                    "ACTIVE", "Role created: " + r.getName() + " (" + RoleLevels.name(level) + ")");
            return r;
        });
        log.info("Role created roleId={} code={} level={} ownerTenantId={} ownerHospitalId={} actorId={}", saved.getId(), code, level,
                ownerTenant, ownerHospital, actor.userId());
        publishSoon();
        if (template == null || ownerTenant == null) {
            return roleView(saved);
        }
        int[] counts = copyTemplate(actor, template, saved, ownerTenant, ownerHospital);
        RoleView v = roleView(saved);
        return new RoleView(v.id(), v.code(), v.name(), v.description(), v.systemDefined(), v.status(), v.assignableScope(),
                v.policyLocked(), v.ownerTenantId(), v.ownerHospitalId(), v.adminLevel(), v.levelName(), template.getName(),
                counts[0], counts[1]);
    }

    /**
     * Starts the new role with the template's effective permissions, written as ALLOW decisions at the role's own
     * scope. Only permissions the creator may delegate there are copied (never protected ones); the rest are skipped.
     */
    private int[] copyTemplate(Actor actor, Role template, Role target, UUID tenantId, UUID hospitalId) {
        Scope scope = hospitalId == null ? scope("TENANT", tenantId, null) : scope("HOSPITAL", tenantId, hospitalId);
        RolePolicy source = policy(actor, template.getId(), scope.type(), tenantId, hospitalId);
        RolePolicy fresh = policy(actor, target.getId(), scope.type(), tenantId, hospitalId);
        Map<String, PolicyEntry> targetEntries = fresh.entries().stream().collect(Collectors.toMap(PolicyEntry::code, e -> e));
        List<PolicyChange> changes = new ArrayList<>();
        int skipped = 0;
        for (PolicyEntry e : source.entries()) {
            if (!e.effective()) {
                continue;
            }
            PolicyEntry t = targetEntries.get(e.code());
            if (t != null && t.canAllow() && !t.protectedPermission()) {
                changes.add(new PolicyChange(e.code(), "ALLOW"));
            } else {
                skipped++;
            }
        }
        if (!changes.isEmpty()) {
            update(actor, new PolicyUpdateRequest(target.getId(), scope.type(), tenantId, hospitalId,
                    "Copied from role " + template.getName(), changes));
        }
        return new int[] {changes.size(), skipped};
    }

    static RoleView roleView(Role r) {
        return new RoleView(r.getId(), r.getCode(), r.getName(), r.getDescription(), r.isSystemDefined(),
                r.getStatus().name(), r.getAssignableScope(), r.isPolicyLocked(), r.getOwnerTenantId(),
                r.getOwnerHospitalId(), r.getAdminLevel(), RoleLevels.name(r.getAdminLevel()), null, null, null);
    }

    // ================================================================== role policy

    public RolePolicy policy(Actor actor, UUID roleId, String scopeType, UUID tenantId, UUID hospitalId) {
        Scope scope = scope(scopeType, tenantId, hospitalId);
        String readOnly = manageDenial(actor, scope);
        if (readOnly != null) {
            requireView(actor, scope);
        }
        PolicyModel.Revisions rev = revisions(scope);
        GlobalPolicy g = store.global(rev.global());
        TenantPolicy t = scope.tenantId() == null ? null : store.tenant(scope.tenantId(), rev.tenant());
        RoleDef role = role(roleId, scope, g);
        return matrix(actor, scope, role, g, t, readOnly, rev.stamp());
    }

    public PolicyPreview preview(Actor actor, PolicyUpdateRequest request) {
        Scope scope = scope(request.scope(), request.tenantId(), request.hospitalId());
        String denial = manageDenial(actor, scope);
        if (denial != null) {
            throw new AccessPolicyViolationException(denial);
        }
        PolicyModel.Revisions rev = revisions(scope);
        GlobalPolicy g = store.global(rev.global());
        TenantPolicy t = scope.tenantId() == null ? null : store.tenant(scope.tenantId(), rev.tenant());
        RoleDef role = role(request.roleId(), scope, g);
        RolePolicy before = matrix(actor, scope, role, g, t, null, rev.stamp());
        validate(before, request.changes(), role);
        GlobalPolicy g2 = g;
        TenantPolicy t2 = t;
        if ("PLATFORM".equals(scope.type())) {
            g2 = withDefaults(g, role.id(), request.changes());
        } else {
            t2 = withOverrides(t == null ? TenantPolicy.empty(scope.tenantId()) : t, scope, role.id(), request.changes(), g);
        }
        RolePolicy after = matrix(actor, scope, role, g2, t2, null, rev.stamp());
        Set<String> beforeSet = effectiveCodes(before);
        Set<String> afterSet = effectiveCodes(after);
        List<String> gained = afterSet.stream().filter(c -> !beforeSet.contains(c)).sorted().toList();
        List<String> lost = beforeSet.stream().filter(c -> !afterSet.contains(c)).sorted().toList();
        Map<String, PolicyEntry> byCode = after.entries().stream()
                .collect(Collectors.toMap(PolicyEntry::code, e -> e));
        List<String> sensitive = new ArrayList<>();
        for (String code : concat(gained, lost)) {
            PolicyEntry e = byCode.get(code);
            if (e != null && (e.protectedPermission() || SENSITIVE_CATEGORIES.contains(e.category())
                    || SENSITIVE_MODULES.contains(e.moduleCode()))) {
                sensitive.add(code);
            }
        }
        return new PolicyPreview(after, gained, lost, affectedUsers(scope, role.id()), sensitive);
    }

    public PolicyUpdateResult update(Actor actor, PolicyUpdateRequest request) {
        Scope scope = scope(request.scope(), request.tenantId(), request.hospitalId());
        String denial = manageDenial(actor, scope);
        if (denial != null) {
            log.warn("Unauthorized permission change attempt actorId={} scope={} tenantId={} hospitalId={}",
                    actor.userId(), scope.type(), scope.tenantId(), scope.hospitalId());
            throw new AccessPolicyViolationException(denial);
        }
        PolicyModel.Revisions rev = revisions(scope);
        GlobalPolicy g = store.global(rev.global());
        TenantPolicy t = scope.tenantId() == null ? null : store.tenant(scope.tenantId(), rev.tenant());
        RoleDef role = role(request.roleId(), scope, g);
        RolePolicy current = matrix(actor, scope, role, g, t, null, rev.stamp());
        List<PolicyChange> effective = validate(current, request.changes(), role);
        Map<String, PolicyEntry> entries = current.entries().stream()
                .collect(Collectors.toMap(PolicyEntry::code, e -> e));
        int changed = Objects.requireNonNull(tx.execute(status -> {
            int n = 0;
            for (PolicyChange change : effective) {
                PolicyEntry entry = entries.get(change.permissionCode());
                PermissionDef p = g.byCode().get(change.permissionCode());
                String previous = entry.value();
                if (previous.equals(change.decision())) {
                    continue;
                }
                if ("PLATFORM".equals(scope.type())) {
                    writeDefault(role.id(), p.id(), change.decision(), actor.userId());
                } else {
                    writeOverride(scope, role.id(), p.id(), change.decision(), request.reason(), actor.userId());
                }
                audit(actor, "PLATFORM".equals(scope.type()) ? "PLATFORM_DEFAULT_CHANGED"
                                : "TENANT".equals(scope.type()) ? "TENANT_OVERRIDE_CHANGED" : "HOSPITAL_OVERRIDE_CHANGED",
                        p.code(), roleIdOrNull(role), role.code(), scope.type(), scope.tenantId(), scope.hospitalId(),
                        previous, change.decision(), request.reason());
                log.info("Permission policy changed actorId={} scope={} tenantId={} hospitalId={} role={} permission={} {}->{}",
                        actor.userId(), scope.type(), scope.tenantId(), scope.hospitalId(), role.code(), p.code(),
                        previous, change.decision());
                n++;
            }
            return n;
        }));
        publishSoon();
        RolePolicy updated = policy(actor, request.roleId(), request.scope(), scope.tenantId(), scope.hospitalId());
        return new PolicyUpdateResult(changed == 0 ? "No changes to save." : "Role permissions updated successfully.",
                changed, updated);
    }

    public PolicyUpdateResult reset(Actor actor, ResetRequest request) {
        Scope scope = scope(request.scope(), request.tenantId(), request.hospitalId());
        String denial = manageDenial(actor, scope);
        if (denial != null) {
            throw new AccessPolicyViolationException(denial);
        }
        PolicyModel.Revisions rev = revisions(scope);
        GlobalPolicy g = store.global(rev.global());
        TenantPolicy t = store.tenant(scope.tenantId(), rev.tenant());
        RoleDef role = role(request.roleId(), scope, g);
        RolePolicy current = matrix(actor, scope, role, g, t, null, rev.stamp());
        List<PolicyChange> changes = current.entries().stream()
                .filter(e -> !"INHERIT".equals(e.value()))
                .map(e -> new PolicyChange(e.code(), "INHERIT"))
                .toList();
        if (changes.isEmpty()) {
            return new PolicyUpdateResult("These permissions already use the inherited defaults.", 0, current);
        }
        validate(current, changes, role);
        int removed = Objects.requireNonNull(tx.execute(status -> {
            for (PolicyChange c : changes) {
                PermissionDef p = g.byCode().get(c.permissionCode());
                PolicyEntry e = current.entries().stream().filter(x -> x.code().equals(c.permissionCode())).findFirst()
                        .orElseThrow();
                writeOverride(scope, role.id(), p.id(), "INHERIT", request.reason(), actor.userId());
                audit(actor, "OVERRIDE_RESET", p.code(), roleIdOrNull(role), role.code(), scope.type(), scope.tenantId(),
                        scope.hospitalId(), e.value(), "INHERIT", request.reason());
            }
            return changes.size();
        }));
        log.info("Permission overrides reset actorId={} scope={} tenantId={} hospitalId={} role={} removed={}",
                actor.userId(), scope.type(), scope.tenantId(), scope.hospitalId(), role.code(), removed);
        publishSoon();
        String message = "HOSPITAL".equals(scope.type())
                ? "Hospital permissions have been restored to the inherited defaults."
                : "Organisation permissions have been restored to the platform defaults.";
        return new PolicyUpdateResult(message, removed,
                policy(actor, request.roleId(), request.scope(), scope.tenantId(), scope.hospitalId()));
    }

    // ================================================================== matrix

    private RolePolicy matrix(Actor actor, Scope scope, RoleDef role, GlobalPolicy g, TenantPolicy t, String readOnly,
                              String stamp) {
        boolean allRoles = PolicyModel.ALL_ROLES.equals(role.id());
        // Roles at or above the administrator's level are view-only. (A role they hold themselves keeps the clearer
        // per-permission "role you hold yourself" explanation below.)
        if (readOnly == null && !allRoles && levels != null && !isPlatformManager(actor)
                && levels.roleLevel(role.id()) >= levels.actorLevel(actor.userId())
                && !resolver.load(actor.userId(), scope.hospitalId()).roles().contains(role.code())) {
            readOnly = "This role is at or above your administration level, so you can view it but not change it.";
        }
        boolean platformScope = "PLATFORM".equals(scope.type());
        boolean hospitalScope = "HOSPITAL".equals(scope.type());
        boolean platformActor = readOnly == null && isPlatformManager(actor);
        EffectiveAccess actorAccess = readOnly != null || platformActor ? null
                : resolver.load(actor.userId(), scope.hospitalId());
        boolean holdsRole = actorAccess != null && !allRoles && actorAccess.roles().contains(role.code());
        TenantPolicy tScope = platformScope ? null : t;
        UUID hScope = hospitalScope ? scope.hospitalId() : null;
        List<PolicyEntry> entries = new ArrayList<>();
        for (CatalogueRow c : catalogue()) {
            if (!c.active) {
                continue;
            }
            PermissionDef p = g.permissions().get(c.id);
            if (p == null) {
                continue;
            }
            Decision platformDefault = allRoles ? null : g.defaults().getOrDefault(role.id(), Map.of()).get(p.id());
            Decision tenantOverride = t == null ? null : t.tenantOverrides().getOrDefault(role.id(), Map.of()).get(p.id());
            Decision hospitalOverride = t == null || scope.hospitalId() == null ? null
                    : t.hospital(scope.hospitalId()).getOrDefault(role.id(), Map.of()).get(p.id());
            String value = name(platformScope ? platformDefault : hospitalScope ? hospitalOverride : tenantOverride);
            PolicyModel.Origin denial = PolicyEngine.allRolesDenial(g, tScope, hScope, p);
            boolean effective;
            String origin;
            String inherited;
            if (allRoles) {
                effective = denial == null;
                origin = denial == null ? "NONE" : denial.name();
                PolicyModel.Origin parent = hospitalScope ? PolicyEngine.allRolesDenial(g, t, null, p) : null;
                inherited = parent == null ? "ALLOW" : "NOT_ALLOWED";
            } else {
                PolicyEngine.RoleDecision rd = PolicyEngine.decide(g, tScope, hScope, role, p);
                effective = rd.decision() == Decision.ALLOW && denial == null;
                origin = denial != null ? denial.name() : rd.origin().name();
                PolicyEngine.RoleDecision parent = platformScope ? PolicyEngine.RoleDecision.NONE
                        : hospitalScope ? PolicyEngine.decide(g, t, null, role, p)
                        : PolicyEngine.decide(g, null, null, role, p);
                inherited = platformScope ? "NOT_ALLOWED" : parent.decision() == Decision.ALLOW ? "ALLOW" : "NOT_ALLOWED";
            }
            String locked = null;
            boolean canAllow;
            boolean canDeny;
            if (readOnly != null) {
                locked = readOnly;
                canAllow = false;
                canDeny = false;
            } else if (platformScope) {
                canAllow = !allRoles;
                canDeny = !allRoles;
            } else if (p.protectedPermission()) {
                locked = "Protected permission: only the Platform Administrator can change it.";
                canAllow = false;
                canDeny = false;
            } else if (role.policyLocked()) {
                locked = "This role's permissions are fixed by the platform.";
                canAllow = false;
                canDeny = false;
            } else {
                Delegation d = hospitalScope ? g.hospitalDelegation(p.id(), t) : g.tenantDelegation(p.id());
                canAllow = d.grant() && !allRoles;
                canDeny = d.deny();
                if (!d.grant() && !d.deny()) {
                    locked = hospitalScope
                            ? ("TENANT".equals(p.scopeType()) ? "Managed at organisation level."
                            : "Not delegated to hospital administrators.")
                            : "Not delegated to organisation administrators.";
                } else if (!d.grant() && !allRoles) {
                    // Deny is possible but Allow is not: say why the Allow button is unavailable.
                    locked = hospitalScope
                            ? ("TENANT".equals(p.scopeType())
                            ? "Can only be allowed at organisation level; this hospital may deny it."
                            : "Allowing this is not delegated to hospital administrators; it can be allowed at organisation level.")
                            : "Allowing this is not delegated to organisation administrators.";
                }
                // What an administrator may grant is decided by the delegation rules (set by the Platform
                // Administrator, narrowed by the organisation), not by the administrator's own clinical access.
                // Granting to a role the administrator holds would be self-promotion.
                if (canAllow && !platformActor && holdsRole) {
                    canAllow = false;
                    locked = locked == null ? "You cannot grant permissions to a role you hold yourself." : locked;
                }
            }
            boolean hasOverride = !"INHERIT".equals(value);
            // Removing an override restores the parent's decision; it is blocked only where it would re-grant a
            // role the administrator holds (self-promotion).
            boolean canInherit = readOnly == null && hasOverride && !(platformScope && allRoles)
                    && !(holdsRole && "DENY".equals(value) && "ALLOW".equals(inherited));
            entries.add(new PolicyEntry(c.code, c.displayName, c.description, c.moduleCode, c.moduleName,
                    c.submoduleCode, c.submoduleName, c.category, c.protectedPermission, name(platformDefault),
                    name(tenantOverride), name(hospitalOverride), denial == null ? null : denial.name(), value,
                    inherited, effective, origin, canAllow, canDeny, canInherit, locked));
        }
        RoleView roleView = allRoles ? new RoleView(null, "ALL_ROLES", "All roles",
                "Restrictions that apply to every role at this scope.", true, "ACTIVE", "HOSPITAL", false, null, null,
                RoleLevels.OPERATIONAL, RoleLevels.name(RoleLevels.OPERATIONAL), null, null, null)
                : roleView(roles.findById(role.id()).orElseThrow());
        return new RolePolicy(roleView, scope.type(), scope.tenantId(), scope.hospitalId(), readOnly == null, readOnly,
                stamp, entries);
    }

    private static String name(Decision d) {
        return d == null ? "INHERIT" : d.name();
    }

    private static Set<String> effectiveCodes(RolePolicy p) {
        return p.entries().stream().filter(PolicyEntry::effective).map(PolicyEntry::code).collect(Collectors.toSet());
    }

    /** Validates every change against the matrix (which already encodes delegation, protection and scope). */
    private List<PolicyChange> validate(RolePolicy current, List<PolicyChange> changes, RoleDef role) {
        Map<String, PolicyEntry> entries = current.entries().stream()
                .collect(Collectors.toMap(PolicyEntry::code, e -> e));
        Map<String, PolicyChange> dedup = new LinkedHashMap<>();
        for (PolicyChange c : changes) {
            dedup.put(c.permissionCode(), c);
        }
        for (PolicyChange c : dedup.values()) {
            PolicyEntry e = entries.get(c.permissionCode());
            if (e == null) {
                throw new InvalidRequestException("One of the selected permissions is not recognised. Refresh the page and try again.");
            }
            if (c.decision().equals(e.value())) {
                continue;
            }
            if (e.protectedPermission() && !"PLATFORM".equals(current.scope())) {
                throw new AccessPolicyViolationException(MSG_PROTECTED);
            }
            boolean ok = switch (c.decision()) {
                case "ALLOW" -> e.canAllow();
                case "DENY" -> e.canDeny();
                default -> e.canInherit();
            };
            if (!ok) {
                String why = e.lockedReason() != null ? e.lockedReason()
                        : "ALLOW".equals(c.decision())
                        ? "This permission is not delegated for granting at this level."
                        : "This change is not delegated to this level.";
                throw new AccessPolicyViolationException(e.displayName() + ": " + why);
            }
            if (PolicyModel.ALL_ROLES.equals(role.id()) && "ALLOW".equals(c.decision())) {
                throw new InvalidRequestException("Restrictions for all roles can only deny permissions.");
            }
        }
        return List.copyOf(dedup.values());
    }

    // ================================================================== delegation

    public List<DelegationRuleView> delegation(Actor actor, UUID tenantId) {
        if (tenantId != null) {
            requireView(actor, scope("TENANT", tenantId, null));
        } else if (!isPlatformManager(actor)) {
            EffectiveAccess base = resolver.load(actor.userId(), null);
            if (!base.has(VIEW)) {
                throw new AccessPolicyViolationException("You do not have permission to view access settings.");
            }
        }
        GlobalPolicy g = global();
        Map<UUID, Delegation> limits = new HashMap<>();
        if (tenantId != null) {
            jdbc.query("SELECT permission_id, allow_grant, allow_deny FROM auth_permission_delegation_rules "
                            + "WHERE tenant_id = ? AND target_scope = 'HOSPITAL' AND active",
                    rs -> { limits.put(rs.getObject(1, UUID.class), new Delegation(rs.getBoolean(2), rs.getBoolean(3))); },
                    tenantId);
        }
        List<DelegationRuleView> out = new ArrayList<>();
        for (CatalogueRow c : catalogue()) {
            if (!c.active) {
                continue;
            }
            Delegation t = g.tenantDelegation(c.id);
            Delegation h = g.hospitalDelegation().getOrDefault(c.id, Delegation.NONE);
            Delegation limit = limits.get(c.id);
            out.add(new DelegationRuleView(c.code, c.displayName, c.moduleCode, c.moduleName, c.submoduleName,
                    c.protectedPermission, c.scopeType, t.grant(), t.deny(), h.grant(), h.deny(),
                    limit == null ? null : limit.grant(), limit == null ? null : limit.deny()));
        }
        return out;
    }

    public PolicyUpdateResult updateDelegation(Actor actor, DelegationUpdateRequest request) {
        boolean platformScope = "PLATFORM".equals(request.scope());
        if (platformScope) {
            if (!isPlatformManager(actor)) {
                throw new AccessPolicyViolationException(MSG_PLATFORM_ONLY);
            }
        } else {
            if (request.tenantId() == null) {
                throw new InvalidRequestException("Select an organisation.");
            }
            String denial = manageDenial(actor, scope("TENANT", request.tenantId(), null));
            if (denial != null) {
                throw new AccessPolicyViolationException(denial);
            }
        }
        GlobalPolicy g = global();
        for (DelegationRuleChange r : request.rules()) {
            PermissionDef p = g.byCode().get(r.permissionCode());
            if (p == null) {
                throw new InvalidRequestException("One of the selected permissions is not recognised. Refresh the page and try again.");
            }
            if (p.protectedPermission() && (r.allowGrant() || r.allowDeny())) {
                throw new AccessPolicyViolationException(MSG_PROTECTED);
            }
            if (!platformScope) {
                if (!"HOSPITAL".equals(r.targetScope())) {
                    throw new AccessPolicyViolationException(MSG_PLATFORM_ONLY);
                }
                Delegation platform = g.hospitalDelegation().getOrDefault(p.id(), Delegation.NONE);
                if ((r.allowGrant() && !platform.grant()) || (r.allowDeny() && !platform.deny())) {
                    throw new AccessPolicyViolationException(
                            "Organisation limits cannot exceed what the Platform Administrator allows.");
                }
            }
        }
        int n = Objects.requireNonNull(tx.execute(status -> {
            int count = 0;
            for (DelegationRuleChange r : request.rules()) {
                PermissionDef p = g.byCode().get(r.permissionCode());
                UUID tenant = platformScope ? null : request.tenantId();
                String previous = upsertDelegation(p.id(), tenant, r.targetScope(), r.allowGrant(), r.allowDeny(),
                        actor.userId());
                String next = delegationValue(r.allowGrant(), r.allowDeny());
                if (!next.equals(previous)) {
                    audit(actor, "DELEGATION_CHANGED", p.code(), null, null, platformScope ? "PLATFORM" : "TENANT",
                            tenant, null, previous, next, r.targetScope() + ": " + Objects.toString(request.reason(), ""));
                    log.info("Delegation rule changed actorId={} tenantId={} target={} permission={} {}->{}",
                            actor.userId(), tenant, r.targetScope(), p.code(), previous, next);
                    count++;
                }
            }
            return count;
        }));
        publishSoon();
        return new PolicyUpdateResult(n == 0 ? "No changes to save." : "Delegation rules updated successfully.", n, null);
    }

    private static String delegationValue(boolean grant, boolean deny) {
        return grant && deny ? "ALLOW_DENY" : grant ? "ALLOW" : deny ? "DENY" : "NONE";
    }

    private String upsertDelegation(UUID permissionId, UUID tenantId, String target, boolean grant, boolean deny,
                                    UUID actorId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, allow_grant, allow_deny, active FROM auth_permission_delegation_rules WHERE permission_id = ? "
                        + "AND tenant_id IS NOT DISTINCT FROM ? AND target_scope = ?", permissionId, tenantId, target);
        if (rows.isEmpty()) {
            jdbc.update("INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, "
                            + "allow_grant, allow_deny, active, created_at, updated_at, created_by, updated_by, version) "
                            + "VALUES (?, ?, ?, ?, ?, ?, TRUE, NOW(), NOW(), ?, ?, 0)",
                    UUID.randomUUID(), permissionId, tenantId, target, grant, deny, actorId, actorId);
            return tenantId == null ? "NONE" : "INHERIT";
        }
        Map<String, Object> row = rows.get(0);
        String previous = Boolean.TRUE.equals(row.get("active"))
                ? delegationValue(Boolean.TRUE.equals(row.get("allow_grant")), Boolean.TRUE.equals(row.get("allow_deny")))
                : "NONE";
        jdbc.update("UPDATE auth_permission_delegation_rules SET allow_grant = ?, allow_deny = ?, active = TRUE, "
                + "updated_at = NOW(), updated_by = ?, version = version + 1 WHERE id = ?", grant, deny, actorId, row.get("id"));
        return previous;
    }

    // ================================================================== history

    public AuditPage history(Actor actor, UUID tenantId, UUID hospitalId, UUID roleId, String permission, int page,
                             int size) {
        int p = Math.max(0, page);
        int s = Math.min(Math.max(1, size), 100);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (!isPlatformManager(actor)) {
            EffectiveAccess base = resolver.load(actor.userId(), hospitalId);
            if (!base.has(AUDIT) || (hospitalId != null && !base.hospitalAuthorized())) {
                throw new AccessPolicyViolationException("You do not have permission to view permission history.");
            }
            EffectiveAccess tenantLevel = resolver.load(actor.userId(), null);
            boolean tenantAdmin = tenantLevel.has(TENANT_MANAGE);
            if (tenantAdmin) {
                where.append(" AND a.tenant_id = ?");
                args.add(tenantLevel.tenantId());
            } else {
                where.append(" AND a.hospital_id = ?");
                args.add(base.hospitalId());
            }
        }
        if (tenantId != null) {
            where.append(" AND a.tenant_id = ?");
            args.add(tenantId);
        }
        if (hospitalId != null) {
            where.append(" AND a.hospital_id = ?");
            args.add(hospitalId);
        }
        if (roleId != null) {
            where.append(" AND a.role_id = ?");
            args.add(roleId);
        }
        if (permission != null && !permission.isBlank()) {
            where.append(" AND a.permission_code = ?");
            args.add(permission.trim());
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM auth_permission_policy_audit a" + where, Long.class,
                args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((long) p * s);
        List<AuditEntry> content = jdbc.query("SELECT a.id, a.created_at, a.actor_user_id, a.action, a.permission_code, "
                        + "pm.display_name, a.role_id, a.role_code, a.scope_type, a.tenant_id, a.hospital_id, "
                        + "a.previous_value, a.new_value, a.reason, a.correlation_id FROM auth_permission_policy_audit a "
                        + "LEFT JOIN auth_permissions pm ON pm.code = a.permission_code" + where
                        + " ORDER BY a.created_at DESC, a.id LIMIT ? OFFSET ?",
                (rs, i) -> new AuditEntry(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant(),
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class),
                        rs.getObject(11, UUID.class), rs.getString(12), rs.getString(13), rs.getString(14),
                        rs.getString(15)), pageArgs.toArray());
        long t = total == null ? 0 : total;
        int pages = (int) ((t + s - 1) / s);
        return new AuditPage(content, p, s, t, pages, (long) (p + 1) * s < t);
    }

    // ================================================================== user effective access

    public UserEffective userEffective(Actor actor, UUID userId, UUID hospitalId) {
        if (!isPlatformManager(actor)) {
            EffectiveAccess mine = resolver.load(actor.userId(), hospitalId);
            if (!mine.has(VIEW) || !mine.hospitalAuthorized()) {
                throw new AccessPolicyViolationException("You do not have permission to view this user's access.");
            }
            UUID targetTenant = jdbc.query("SELECT organization_id FROM auth_user_accounts WHERE id = ?",
                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null, userId);
            if (targetTenant == null || !targetTenant.equals(mine.tenantId())) {
                throw new ResourceNotFoundException("User not found");
            }
        }
        EffectivePermissionResolver.Explained explained = resolver.explain(userId, hospitalId);
        GlobalPolicy g = global();
        Map<String, CatalogueRow> byCode = catalogue().stream().collect(Collectors.toMap(c -> c.code, c -> c));
        List<EffectivePermissionView> permissions = explained.origins().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> {
                    CatalogueRow c = byCode.get(e.getKey());
                    return new EffectivePermissionView(e.getKey(), c == null ? e.getKey() : c.displayName,
                            c == null ? null : c.moduleName, c == null ? null : c.submoduleName, e.getValue().name());
                })
                .toList();
        EffectiveAccess a = explained.access();
        return new UserEffective(a.userId(), a.tenantId(), a.hospitalId(), a.hospitalAuthorized(), a.stamp(),
                List.copyOf(a.roles()), permissions);
    }

    // ================================================================== scope & authority

    Scope scope(String type, UUID tenantId, UUID hospitalId) {
        return switch (type == null ? "" : type) {
            case "PLATFORM" -> new Scope("PLATFORM", null, null);
            case "TENANT" -> {
                if (tenantId == null) {
                    throw new InvalidRequestException("Select an organisation.");
                }
                yield new Scope("TENANT", tenantId, null);
            }
            case "HOSPITAL" -> {
                if (hospitalId == null) {
                    throw new InvalidRequestException("Select a hospital.");
                }
                UUID owner = hospitals.tenantOf(hospitalId)
                        .orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
                if (tenantId != null && !tenantId.equals(owner)) {
                    throw new InvalidRequestException("The hospital does not belong to the selected organisation.");
                }
                yield new Scope("HOSPITAL", owner, hospitalId);
            }
            default -> throw new InvalidRequestException("Scope must be PLATFORM, TENANT or HOSPITAL.");
        };
    }

    boolean isPlatformManager(Actor actor) {
        return actor.prime() || resolver.load(actor.userId(), null).has(PLATFORM_MANAGE);
    }

    /** Null when the actor may change the scope; otherwise the friendly reason. */
    String manageDenial(Actor actor, Scope scope) {
        if (isPlatformManager(actor)) {
            return null;
        }
        if ("PLATFORM".equals(scope.type())) {
            return MSG_PLATFORM_ONLY;
        }
        EffectiveAccess base = resolver.load(actor.userId(), null);
        boolean tenantManager = base.has(TENANT_MANAGE) && scope.tenantId().equals(base.tenantId());
        if ("TENANT".equals(scope.type())) {
            return tenantManager ? null : MSG_OWN_TENANT;
        }
        if (tenantManager) {
            return null;
        }
        EffectiveAccess h = resolver.load(actor.userId(), scope.hospitalId());
        boolean hospitalManager = h.active() && h.hospitalAuthorized() && scope.hospitalId().equals(h.hospitalId())
                && h.has(HOSPITAL_MANAGE);
        return hospitalManager ? null : MSG_HOSPITAL;
    }

    private void requireView(Actor actor, Scope scope) {
        if (isPlatformManager(actor)) {
            return;
        }
        if ("PLATFORM".equals(scope.type())) {
            EffectiveAccess base = resolver.load(actor.userId(), null);
            if (base.has(VIEW)) {
                return;   // anyone allowed to view access settings may see the platform defaults
            }
            throw new AccessPolicyViolationException("You do not have permission to view access settings.");
        }
        EffectiveAccess base = resolver.load(actor.userId(), null);
        if (base.has(VIEW) && scope.tenantId().equals(base.tenantId())
                && ("TENANT".equals(scope.type()) || base.has(TENANT_MANAGE))) {
            return;
        }
        if ("HOSPITAL".equals(scope.type())) {
            EffectiveAccess h = resolver.load(actor.userId(), scope.hospitalId());
            if (h.active() && h.hospitalAuthorized() && scope.hospitalId().equals(h.hospitalId()) && h.has(VIEW)) {
                return;
            }
            throw new AccessPolicyViolationException(MSG_HOSPITAL);
        }
        throw new AccessPolicyViolationException(MSG_OWN_TENANT);
    }

    private RoleDef role(UUID roleId, Scope scope, GlobalPolicy g) {
        if (roleId == null) {
            if ("PLATFORM".equals(scope.type())) {
                throw new InvalidRequestException("Select a role.");
            }
            return new RoleDef(PolicyModel.ALL_ROLES, "ALL_ROLES", "All roles", false, true, null, null, "HOSPITAL");
        }
        RoleDef role = g.roles().get(roleId);
        if (role == null || (role.ownerTenantId() != null && !role.ownerTenantId().equals(scope.tenantId()))) {
            throw new ResourceNotFoundException("Role not found");
        }
        if (role.ownerHospitalId() != null && scope.hospitalId() != null && !role.ownerHospitalId().equals(scope.hospitalId())) {
            throw new ResourceNotFoundException("Role not found");
        }
        return role;
    }

    private static UUID roleIdOrNull(RoleDef role) {
        return PolicyModel.ALL_ROLES.equals(role.id()) ? null : role.id();
    }

    private PolicyModel.Revisions revisions(Scope scope) {
        PolicyStore.Revisions r = store.revisions(scope.tenantId(), new UUID(0L, 0L));
        return new PolicyModel.Revisions(r.global(), r.tenant(), r.stamp());
    }

    private GlobalPolicy global() {
        return store.global(store.revisions(null, new UUID(0L, 0L)).global());
    }

    private long affectedUsers(Scope scope, UUID roleId) {
        boolean all = PolicyModel.ALL_ROLES.equals(roleId);
        String roleFilter = all ? "" : " AND a.role_id = ?";
        List<Object> args = new ArrayList<>();
        if (!all) {
            args.add(roleId);
        }
        String sql = "SELECT COUNT(DISTINCT a.user_account_id) FROM auth_user_role_assignments a "
                + "WHERE a.status = 'ACTIVE' AND (a.effective_until IS NULL OR a.effective_until > NOW())" + roleFilter;
        if ("TENANT".equals(scope.type())) {
            sql += " AND a.organization_id = ?";
            args.add(scope.tenantId());
        } else if ("HOSPITAL".equals(scope.type())) {
            sql += " AND a.organization_id = ? AND (a.hospital_id = ? OR (a.hospital_id IS NULL AND EXISTS ("
                    + "SELECT 1 FROM auth_user_accounts u WHERE u.id = a.user_account_id "
                    + "AND (u.primary_hospital_id IS NULL OR u.primary_hospital_id = ?))))";
            args.add(scope.tenantId());
            args.add(scope.hospitalId());
            args.add(scope.hospitalId());
        }
        Long n = jdbc.queryForObject(sql, Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    // ================================================================== writes

    private void writeDefault(UUID roleId, UUID permissionId, String decision, UUID actorId) {
        if ("INHERIT".equals(decision)) {
            jdbc.update("UPDATE auth_role_permissions SET status = 'REVOKED', updated_at = NOW(), updated_by = ?, "
                    + "version = version + 1 WHERE role_id = ? AND permission_id = ? AND status = 'ACTIVE'",
                    actorId, roleId, permissionId);
            return;
        }
        int updated = jdbc.update("UPDATE auth_role_permissions SET effect = ?, status = 'ACTIVE', updated_at = NOW(), "
                + "updated_by = ?, version = version + 1 WHERE role_id = ? AND permission_id = ?",
                decision, actorId, roleId, permissionId);
        if (updated == 0) {
            jdbc.update("INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, "
                            + "updated_at, created_by, updated_by, version) VALUES (?, ?, ?, ?, 'ACTIVE', NOW(), NOW(), ?, ?, 0)",
                    UUID.randomUUID(), roleId, permissionId, decision, actorId, actorId);
        }
    }

    private void writeOverride(Scope scope, UUID roleId, UUID permissionId, String decision, String reason,
                               UUID actorId) {
        UUID role = PolicyModel.ALL_ROLES.equals(roleId) ? null : roleId;
        UUID hospital = "HOSPITAL".equals(scope.type()) ? scope.hospitalId() : null;
        if ("INHERIT".equals(decision)) {
            jdbc.update("DELETE FROM auth_role_permission_overrides WHERE tenant_id = ? AND hospital_id IS NOT DISTINCT FROM ? "
                    + "AND role_id IS NOT DISTINCT FROM ? AND permission_id = ?", scope.tenantId(), hospital, role, permissionId);
            return;
        }
        int updated = jdbc.update("UPDATE auth_role_permission_overrides SET decision = ?, reason = ?, updated_at = NOW(), "
                        + "updated_by = ?, version = version + 1 WHERE tenant_id = ? AND hospital_id IS NOT DISTINCT FROM ? "
                        + "AND role_id IS NOT DISTINCT FROM ? AND permission_id = ?",
                decision, trim(reason), actorId, scope.tenantId(), hospital, role, permissionId);
        if (updated == 0) {
            jdbc.update("INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, "
                            + "decision, reason, created_at, updated_at, created_by, updated_by, version) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW(), ?, ?, 0)",
                    UUID.randomUUID(), scope.tenantId(), hospital, role, permissionId, decision, trim(reason), actorId,
                    actorId);
        }
    }

    private void audit(Actor actor, String action, String permissionCode, UUID roleId, String roleCode, String scopeType,
                       UUID tenantId, UUID hospitalId, String previous, String next, String reason) {
        jdbc.update("INSERT INTO auth_permission_policy_audit (id, actor_user_id, action, permission_code, role_id, "
                        + "role_code, scope_type, tenant_id, hospital_id, previous_value, new_value, reason, correlation_id, "
                        + "created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), actor.userId(), action, permissionCode, roleId, roleCode, scopeType, tenantId,
                hospitalId, previous, next, trim(reason), MDC.get("correlationId"), Timestamp.from(Instant.now()));
    }

    private static String trim(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String r = reason.trim();
        return r.length() > 500 ? r.substring(0, 500) : r;
    }

    private void publishSoon() {
        try {
            publisher.publishChanges();
        } catch (RuntimeException ex) {
            log.debug("Immediate revision publish skipped: {}", ex.getMessage());
        }
    }

    // ================================================================== hypothetical policies (preview)

    private static GlobalPolicy withDefaults(GlobalPolicy g, UUID roleId, List<PolicyChange> changes) {
        Map<UUID, Map<UUID, Decision>> defaults = new HashMap<>(g.defaults());
        Map<UUID, Decision> role = new HashMap<>(defaults.getOrDefault(roleId, Map.of()));
        for (PolicyChange c : changes) {
            PermissionDef p = g.byCode().get(c.permissionCode());
            if ("INHERIT".equals(c.decision())) {
                role.remove(p.id());
            } else {
                role.put(p.id(), Decision.valueOf(c.decision()));
            }
        }
        defaults.put(roleId, role);
        return new GlobalPolicy(g.revision(), g.permissions(), g.byCode(), g.roles(), defaults, g.tenantDelegation(),
                g.hospitalDelegation());
    }

    private static TenantPolicy withOverrides(TenantPolicy t, Scope scope, UUID roleId, List<PolicyChange> changes,
                                              GlobalPolicy g) {
        Map<UUID, Map<UUID, Decision>> tenant = deepCopy(t.tenantOverrides());
        Map<UUID, Map<UUID, Map<UUID, Decision>>> hospital = new HashMap<>();
        t.hospitalOverrides().forEach((h, m) -> hospital.put(h, deepCopy(m)));
        Map<UUID, Map<UUID, Decision>> target = "HOSPITAL".equals(scope.type())
                ? hospital.computeIfAbsent(scope.hospitalId(), k -> new HashMap<>()) : tenant;
        Map<UUID, Decision> role = target.computeIfAbsent(roleId, k -> new HashMap<>());
        for (PolicyChange c : changes) {
            PermissionDef p = g.byCode().get(c.permissionCode());
            if ("INHERIT".equals(c.decision())) {
                role.remove(p.id());
            } else {
                role.put(p.id(), Decision.valueOf(c.decision()));
            }
        }
        return new TenantPolicy(t.tenantId(), t.revision(), tenant, hospital, t.hospitalLimits());
    }

    private static Map<UUID, Map<UUID, Decision>> deepCopy(Map<UUID, Map<UUID, Decision>> in) {
        Map<UUID, Map<UUID, Decision>> out = new HashMap<>();
        in.forEach((k, v) -> out.put(k, new HashMap<>(v)));
        return out;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    // ================================================================== catalogue rows

    record CatalogueRow(UUID id, String code, String displayName, String description, String moduleCode,
                        String moduleName, String submoduleCode, String submoduleName, String actionCode,
                        String category, String scopeType, boolean protectedPermission, boolean active,
                        int displayOrder) {
    }

    private volatile List<CatalogueRow> catalogueCache;
    private volatile long catalogueRevision = -1;

    List<CatalogueRow> catalogue() {
        long rev = store.revisions(null, new UUID(0L, 0L)).global();
        List<CatalogueRow> cached = catalogueCache;
        if (cached != null && catalogueRevision == rev) {
            return cached;
        }
        List<CatalogueRow> rows = jdbc.query("SELECT p.id, p.code, p.display_name, p.description, p.module_code, "
                        + "COALESCE(m.display_name, p.module_code), p.submodule_code, p.submodule_name, p.action_code, "
                        + "p.category, p.scope_type, p.protected_permission, p.status = 'ACTIVE', p.display_order "
                        + "FROM auth_permissions p LEFT JOIN auth_permission_modules m ON m.code = p.module_code "
                        + "ORDER BY COALESCE(m.display_order, 100000), p.display_order, p.code",
                (rs, i) -> new CatalogueRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getString(9), rs.getString(10), rs.getString(11), rs.getBoolean(12), rs.getBoolean(13),
                        rs.getInt(14)));
        catalogueCache = List.copyOf(rows);
        catalogueRevision = rev;
        return catalogueCache;
    }
}

package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.auth.authz.PolicyModel.Assignment;
import com.tattvamedha.moms.auth.authz.PolicyModel.GlobalPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.Origin;
import com.tattvamedha.moms.auth.authz.PolicyModel.RoleDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.TenantPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.UserData;
import com.tattvamedha.moms.auth.authz.PolicyStore.Revisions;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import com.tattvamedha.moms.common.authz.EffectiveAccessLoader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The single place where MOMS decides what a user may do: resolves the effective permission set of a user for
 * a hospital context. Every resource server obtains its sets from here (directly or through the shared cache).
 *
 * <p>Resolution: (1) user and account state, (2) authorised tenant/hospital context, (3) applicable, currently
 * valid role assignments of active roles, (4) platform defaults, (5) organisation overrides, (6) hospital
 * overrides, (7) protected rules and delegation limits, then additive combination with absolute denials
 * ({@link PolicyEngine}). Contextual (record-level) rules remain in the business services.
 */
@Service
public class EffectivePermissionResolver implements EffectiveAccessLoader {

    private static final Logger log = LoggerFactory.getLogger(EffectivePermissionResolver.class);

    /** Context the permissions are computed for. */
    public record Context(UUID tenantId, UUID hospitalId, boolean hospitalAuthorized) {
    }

    /** Detailed result with the origin of every granted permission (for "why" screens and previews). */
    public record Explained(EffectiveAccess access, Map<String, Origin> origins, Set<String> deniedByProtectedRule) {
    }

    private record Key(UUID userId, UUID requestedHospitalId) {
    }

    private final PolicyStore store;
    private final HospitalTenantLookup hospitals;
    private final AuthzRevisionPublisher publisher;
    private final Map<Key, EffectiveAccess> memo = new ConcurrentHashMap<>();

    public EffectivePermissionResolver(PolicyStore store, HospitalTenantLookup hospitals, AuthzRevisionPublisher publisher) {
        this.store = store;
        this.hospitals = hospitals;
        this.publisher = publisher;
    }

    @Override
    public EffectiveAccess load(UUID userId, UUID requestedHospitalId) {
        Key key = new Key(userId, requestedHospitalId);
        EffectiveAccess cached = memo.get(key);
        if (cached != null && (cached.expiresAt() == null || Instant.now().isBefore(cached.expiresAt()))) {
            Revisions now = store.revisions(cached.tenantId(), userId);
            if (now.stamp().equals(cached.stamp())) {
                return cached;
            }
        }
        EffectiveAccess access = explain(userId, requestedHospitalId).access();
        if (memo.size() > 100_000) {
            memo.clear();
        }
        memo.put(key, access);
        publisher.share(access);
        return access;
    }

    public Explained explain(UUID userId, UUID requestedHospitalId) {
        UserData guess = store.cachedUser(userId);
        UUID tenantGuess = guess == null ? null : guessTenant(guess, requestedHospitalId);
        Revisions revisions = store.revisions(tenantGuess, userId);
        UserData user = store.user(userId, revisions.user());
        Instant now = Instant.now();
        if (!user.exists() || !user.active()) {
            return new Explained(new EffectiveAccess(userId, user.organizationId(), null, requestedHospitalId,
                    false, revisions.stamp(), Set.of(), Set.of(), List.of(), null, false), Map.of(), Set.of());
        }
        Context context = context(user, requestedHospitalId, now);
        if (!Objects.equals(context.tenantId(), tenantGuess)) {
            revisions = store.revisions(context.tenantId(), userId);
            if (revisions.user() != user.revision()) {
                user = store.user(userId, revisions.user());
                context = context(user, requestedHospitalId, now);
            }
        }
        GlobalPolicy global = store.global(revisions.global());
        TenantPolicy tenant = context.tenantId() == null ? null
                : store.tenant(context.tenantId(), revisions.tenant());

        List<RoleDef> roles = new ArrayList<>();
        Instant expiresAt = null;
        for (Assignment a : user.assignments()) {
            expiresAt = earliestChange(expiresAt, a, now);
            if (!validNow(a, now) || !applies(user, a, context)) {
                continue;
            }
            RoleDef role = global.roles().get(a.roleId());
            if (role != null && role.active() && roleUsable(role, context)) {
                roles.add(role);
            }
        }
        PolicyEngine.Result result = PolicyEngine.evaluate(global, tenant, context.hospitalId(), roles, user.staffGrants());
        Set<String> roleCodes = new TreeSet<>();
        roles.forEach(r -> roleCodes.add(r.code()));
        EffectiveAccess access = new EffectiveAccess(userId, context.tenantId(), context.hospitalId(), requestedHospitalId,
                requestedHospitalId == null || context.hospitalAuthorized(), revisions.stamp(),
                new TreeSet<>(result.granted().keySet()), roleCodes, authorizedHospitals(user, now), expiresAt, true);
        log.debug("Resolved permissions userId={} tenantId={} hospitalId={} count={} stamp={}", userId,
                context.tenantId(), context.hospitalId(), access.permissions().size(), access.stamp());
        return new Explained(access, new LinkedHashMap<>(result.granted()), result.denied());
    }

    /** Resolves the context; a hospital the user may not work in falls back to the user's default context. */
    Context context(UserData user, UUID requested, Instant now) {
        Context fallback = new Context(user.prime() ? null : user.organizationId(), user.primaryHospitalId(), true);
        if (requested == null) {
            return fallback;
        }
        if (requested.equals(user.primaryHospitalId())) {
            return new Context(user.organizationId(), requested, true);
        }
        UUID owner = hospitals.tenantOf(requested).orElse(null);
        if (owner == null) {
            return unauthorized(fallback);
        }
        if (user.prime()) {
            return new Context(owner, requested, true);
        }
        if (user.organizationId() == null || !owner.equals(user.organizationId())) {
            return unauthorized(fallback);
        }
        boolean authorized = false;
        for (Assignment a : user.assignments()) {
            if (!validNow(a, now) || !owner.equals(a.organizationId())) {
                continue;
            }
            if (requested.equals(a.hospitalId())
                    || (a.hospitalId() == null && user.primaryHospitalId() == null)) {
                authorized = true;
                break;
            }
        }
        return authorized ? new Context(owner, requested, true) : unauthorized(fallback);
    }

    private static Context unauthorized(Context fallback) {
        return new Context(fallback.tenantId(), fallback.hospitalId(), false);
    }

    private UUID guessTenant(UserData user, UUID requested) {
        if (user.prime()) {
            return requested == null ? null : hospitals.tenantOf(requested).orElse(null);
        }
        return user.organizationId();
    }

    /**
     * Platform-wide assignments (no organisation) apply everywhere; organisation-wide assignments apply to the
     * organisation's hospitals, but for a hospital-based user only to the primary hospital (as before Phase 8);
     * hospital assignments apply only to their hospital.
     */
    static boolean applies(UserData user, Assignment a, Context c) {
        if (a.organizationId() == null && a.hospitalId() == null) {
            return true;
        }
        if (c.tenantId() == null || !c.tenantId().equals(a.organizationId())) {
            return false;
        }
        if (a.hospitalId() != null) {
            return a.hospitalId().equals(c.hospitalId());
        }
        return user.primaryHospitalId() == null || c.hospitalId() == null
                || c.hospitalId().equals(user.primaryHospitalId());
    }

    /** A role owned by an organisation or hospital applies only inside it. */
    private static boolean roleUsable(RoleDef role, Context c) {
        if (role.ownerTenantId() != null && !role.ownerTenantId().equals(c.tenantId())) {
            return false;
        }
        return role.ownerHospitalId() == null || role.ownerHospitalId().equals(c.hospitalId());
    }

    private static boolean validNow(Assignment a, Instant now) {
        return (a.effectiveFrom() == null || !a.effectiveFrom().isAfter(now))
                && (a.effectiveUntil() == null || a.effectiveUntil().isAfter(now));
    }

    private static Instant earliestChange(Instant current, Assignment a, Instant now) {
        Instant candidate = null;
        if (a.effectiveFrom() != null && a.effectiveFrom().isAfter(now)) {
            candidate = a.effectiveFrom();
        }
        if (a.effectiveUntil() != null && a.effectiveUntil().isAfter(now)
                && (candidate == null || a.effectiveUntil().isBefore(candidate))) {
            candidate = a.effectiveUntil();
        }
        if (candidate == null) {
            return current;
        }
        return current == null || candidate.isBefore(current) ? candidate : current;
    }

    private static List<UUID> authorizedHospitals(UserData user, Instant now) {
        Set<UUID> out = new LinkedHashSet<>();
        if (user.primaryHospitalId() != null) {
            out.add(user.primaryHospitalId());
        }
        for (Assignment a : user.assignments()) {
            if (a.hospitalId() != null && validNow(a, now)) {
                out.add(a.hospitalId());
            }
        }
        return List.copyOf(out);
    }

    public void evictAll() {
        memo.clear();
        store.evictAll();
    }
}

package com.tattvamedha.moms.tenant.security;

import com.tattvamedha.moms.tenant.exception.ForbiddenOperationException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Central tenant-scope enforcement; controllers never trust tenant IDs alone. */
@Component
public class TenantAccessGuard {
    public void requirePrime(CurrentActor actor) {
        if (!actor.primeSuperAdmin()) {
            throw new ForbiddenOperationException("Prime Super Admin access is required");
        }
    }

    public void requireTenantScope(CurrentActor actor, UUID tenantId) {
        if (!actor.primeSuperAdmin() && !Objects.equals(actor.organizationId(), tenantId)) {
            throw new ForbiddenOperationException("Tenant access is outside your organization scope");
        }
    }
}

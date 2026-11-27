package com.tattvamedha.moms.hospital.security;

import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.exception.ForbiddenOperationException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Enforces hospital authorization boundaries.
 *
 * <p>Prime Super Admin has platform scope. Tenant administrators remain inside
 * their tenant. A hospital-scoped administrator remains inside the hospital
 * identified by the JWT even when the account also has hospital.update.
 */
@Component
public class HospitalAccessGuard {

    public void requireTenantScope(CurrentActor actor, UUID tenantId) {
        if (actor.primeSuperAdmin()) {
            return;
        }
        if (actor.organizationId() == null) {
            throw new ForbiddenOperationException("Authenticated user has no tenant scope");
        }
        if (!Objects.equals(actor.organizationId(), tenantId)) {
            throw new ForbiddenOperationException("Hospital operation is outside your tenant scope");
        }
    }

    public void requireHospitalRead(CurrentActor actor, Hospital hospital) {
        requireTenantScope(actor, hospital.getTenantId());
        if (!actor.primeSuperAdmin()
                && actor.hospitalId() != null
                && !Objects.equals(actor.hospitalId(), hospital.getId())) {
            throw new ForbiddenOperationException("Hospital operation is outside your branch scope");
        }
    }

    public void requireBranchAdministration(CurrentActor actor, Hospital hospital) {
        requireHospitalRead(actor, hospital);
        if (!actor.primeSuperAdmin() && !actor.has("hospital.update")) {
            throw new ForbiddenOperationException("Hospital administration authority is required");
        }
    }

    public void requireInternalManagement(CurrentActor actor, Hospital hospital) {
        requireHospitalRead(actor, hospital);
        if (!actor.primeSuperAdmin() && !actor.has("hospital.internal.manage")) {
            throw new ForbiddenOperationException("Hospital internal-management authority is required");
        }
    }
}

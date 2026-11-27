package com.tattvamedha.moms.department.security;

import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.exception.ForbiddenOperationException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class DepartmentAccessGuard {
    public void requireTenantScope(CurrentActor actor, UUID tenantId) {
        if (actor.primeSuperAdmin()) return;
        if (actor.organizationId() == null) throw new ForbiddenOperationException("Authenticated user has no tenant scope");
        if (!Objects.equals(actor.organizationId(), tenantId)) throw new ForbiddenOperationException("Department operation is outside your tenant scope");
    }

    public void requireHospitalScope(CurrentActor actor, UUID tenantId, UUID hospitalId) {
        requireTenantScope(actor, tenantId);
        // Own hospital, or another one auth-service confirmed for this request (multi-hospital staff).
        if (!actor.primeSuperAdmin() && actor.hospitalId() != null && !Objects.equals(actor.hospitalId(), hospitalId)
                && !com.tattvamedha.moms.common.authz.AuthzContext.hospitalAuthorized(actor.organizationId(), hospitalId)) {
            throw new ForbiddenOperationException("You do not have access to this hospital.");
        }
    }

    public void requireRead(CurrentActor actor, Department department) {
        requireHospitalScope(actor, department.getTenantId(), department.getHospitalId());
    }

    public void requireManage(CurrentActor actor, Department department) {
        requireRead(actor, department);
        if (!actor.primeSuperAdmin()
                && !actor.has("department.update")
                && !actor.has("department.status.update")
                && !actor.has("department.head.assign")
                && !actor.has("department.delete")) {
            throw new ForbiddenOperationException("Department management authority is required");
        }
    }
}

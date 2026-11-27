package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The signed-in user's own roles: every role in force right now, highest first, and the highest one on its own.
 * Only roles that actually grant access are listed (active assignment, inside its dates, role not disabled).
 */
public record MyRolesResponse(Role highest, List<Role> roles) {

    public record Role(
            String code,
            String name,
            String description,
            /** PLATFORM, TENANT, HOSPITAL or DEPARTMENT - how widely the role reaches. */
            String scope,
            boolean systemDefined,
            int permissionCount,
            UUID hospitalId,
            UUID departmentId,
            Instant assignedFrom,
            Instant assignedUntil) { }
}

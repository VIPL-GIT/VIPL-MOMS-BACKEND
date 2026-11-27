package com.tattvamedha.moms.department.security;

import java.util.Set;
import java.util.UUID;

public record CurrentActor(
        UUID userId,
        UUID organizationId,
        UUID hospitalId,
        boolean primeSuperAdmin,
        Set<String> authorities
) {
    public boolean has(String authority) { return authorities.contains(authority); }
}

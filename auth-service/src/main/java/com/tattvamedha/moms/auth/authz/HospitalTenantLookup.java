package com.tattvamedha.moms.auth.authz;

import java.util.Optional;
import java.util.UUID;

/** Which organisation owns a hospital (hospital-service is the source of truth). */
public interface HospitalTenantLookup {
    Optional<UUID> tenantOf(UUID hospitalId);
}

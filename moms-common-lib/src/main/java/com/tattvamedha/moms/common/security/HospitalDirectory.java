package com.tattvamedha.moms.common.security;

import java.util.Optional;
import java.util.UUID;

/**
 * Answers "which tenant owns this hospital?" using hospital-service as the system of record. Used to validate a
 * hospital chosen by a tenant-level administrator.
 */
public interface HospitalDirectory {

    /** The owning tenant, or empty if the hospital does not exist. Throws ExternalServiceException if unreachable. */
    Optional<UUID> tenantOf(UUID hospitalId);
}

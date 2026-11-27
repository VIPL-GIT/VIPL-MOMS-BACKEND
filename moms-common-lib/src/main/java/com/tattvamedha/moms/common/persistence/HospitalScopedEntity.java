package com.tattvamedha.moms.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A record owned by exactly one tenant and one hospital. Ownership never changes after creation. */
@Getter
@Setter
@MappedSuperclass
public abstract class HospitalScopedEntity extends AuditableEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private UUID hospitalId;
}

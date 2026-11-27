package com.tattvamedha.moms.servicecatalog.repository;

import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for Healthcare service. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface HealthcareServiceRepository extends JpaRepository<HealthcareService, UUID>, JpaSpecificationExecutor<HealthcareService> {

    Optional<HealthcareService> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCase(UUID tenantId, UUID hospitalId, String code);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String code, UUID id);

    /** Locks the row for permanent deletion so concurrent deletes and edits are serialized. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from HealthcareService e where e.id = :id and e.tenantId = :t and e.hospitalId = :h")
    java.util.Optional<HealthcareService> lockForDelete(@org.springframework.data.repository.query.Param("id") java.util.UUID id, @org.springframework.data.repository.query.Param("t") java.util.UUID t, @org.springframework.data.repository.query.Param("h") java.util.UUID h);
}

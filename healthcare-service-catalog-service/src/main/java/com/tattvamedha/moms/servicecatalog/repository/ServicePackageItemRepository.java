package com.tattvamedha.moms.servicecatalog.repository;

import com.tattvamedha.moms.servicecatalog.entity.ServicePackageItem;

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

/** Persistence for Package item. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ServicePackageItemRepository extends JpaRepository<ServicePackageItem, UUID>, JpaSpecificationExecutor<ServicePackageItem> {

    Optional<ServicePackageItem> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}

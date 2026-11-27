package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.Asset;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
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

/** Persistence for Asset. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface AssetRepository extends JpaRepository<Asset, UUID>, JpaSpecificationExecutor<Asset> {

    Optional<Asset> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByTenantIdAndHospitalIdAndAssetTagIgnoreCase(UUID tenantId, UUID hospitalId, String assetTag);
    boolean existsByTenantIdAndHospitalIdAndAssetTagIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String assetTag, UUID id);
}
